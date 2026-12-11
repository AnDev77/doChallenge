#!/usr/bin/env bash
set -euo pipefail
# Explicit local acceptance only. No push, remote CI, AWS, approval or scheduling.
repo=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$repo"
umask 077
prepare=false
monitor=false
case ${1:-} in
 --prepare) prepare=true;symbol=CAMT;;
 --monitor) prepare=true;monitor=true;symbol=CAMT;;
 *) symbol=${1:-CAMT};;
esac
case "$symbol" in CAMT|SPCX|AVGO|QQQ|SPY) ;; *) echo 'Unsupported symbol'; exit 2;; esac
secrets="$repo/.env.local-news"
python3 - "$secrets" "$prepare" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1])
values=dict(line.split('=',1) for line in p.read_text(encoding='utf-8-sig').splitlines() if line and not line.startswith('#') and '=' in line) if p.exists() else {}
missing=[key for key in ('ALPACA_API_KEY_ID','ALPACA_API_SECRET_KEY','GEMINI_API_KEY') if not values.get(key,'').strip()]
if missing and sys.argv[2] != 'true':
    print('LOCAL_NEWS_SETTINGS_MISSING '+','.join(missing));sys.exit(2)
if values.get('ALPACA_TRADING_ENVIRONMENT','paper') not in ('paper','live'):
    print('LOCAL_NEWS_TRADING_ENVIRONMENT_INVALID');sys.exit(2)
print('LOCAL_NEWS_SETTINGS_CHECKED (values hidden)')
PY
state="$repo/deploy/runtime/local-news"
mkdir -p "$state"
settings="$state/database.env"
if [[ ! -f "$settings" ]]; then
  python3 - "$settings" <<'PY'
from pathlib import Path
import secrets,sys
Path(sys.argv[1]).write_text(''.join(f'{k}={secrets.token_hex(32)}\n' for k in ('DB_PASSWORD','MYSQL_ROOT_PASSWORD','JWT_SECRET')))
PY
fi
chmod 600 "$secrets" "$settings"
compose=(docker compose -p shockgraph-news-actual-local --env-file "$secrets" --env-file "$settings" -f deploy/local/news-actual.yaml)
"${compose[@]}" config --quiet
# Start the existing isolated search stack too: WSL services may stop between sessions.
docker compose -p shockgraph-local-validation -f deploy/search/compose.yaml -f deploy/local/compose.yaml up -d --wait --wait-timeout 300
"${compose[@]}" up -d --no-build --wait --wait-timeout 300 mysql redis
if [[ "$prepare" == true ]]; then
 "${compose[@]}" up -d --no-build --wait --wait-timeout 300 api
 "${compose[@]}" exec -T api curl -fsS --max-time 10 http://127.0.0.1:18090/actuator/health
 echo LOCAL_NEWS_API_PREPARED_NO_PROVIDER_CALLS
 if [[ "$monitor" == true ]]; then "${compose[@]}" logs --follow --tail 0 api;fi
 exit 0
fi
run_dir="$state/$(date -u +%Y%m%dT%H%M%SZ)-$symbol"
mkdir -p "$run_dir/capture"
base=(docker run --rm --network host --no-healthcheck --memory 768m --cpus 1 --user "$(id -u):$(id -g)"
 --env-file "$secrets" --env-file "$settings"
 -e SPRING_PROFILES_ACTIVE=prod -e SPRING_MAIN_WEB_APPLICATION_TYPE=none
 -e 'SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:13326/shockgraph_news_local_actual?serverTimezone=UTC&characterEncoding=UTF-8'
 -e DB_USER=sg_local_news -e REDIS_HOST=127.0.0.1 -e SPRING_DATA_REDIS_PORT=16389
 -e MANAGEMENT_HEALTH_MAIL_ENABLED=false -e APP_NEWS_ENABLED=true
 -e APP_DAILY_NEWS_SOURCE=incremental -e APP_BRIEFING_SEARCH_ENDPOINT=http://127.0.0.1:19200
 -v "$state:/local-news" --entrypoint java)
operator(){
 local log=$1;shift
 if ! "${base[@]}" "$@" > "$run_dir/$log.log" 2>&1; then
   echo "LOCAL_NEWS_STEP_FAILED step=$log privateLog=$run_dir/$log.log";return 1
 fi
 echo "LOCAL_NEWS_STEP_PASSED step=$log"
}
# News first: its observed timestamps must precede the market/capture cutoff.
operator collect -e BRIEFING_CHAT_PROVIDER=none shockgraph-api:local-validation -Xmx384m -jar /app/app.jar \
 --app.news.operator.action=collect --app.news.symbols="$symbol" --app.news.initial-lookback=P7D
operator index -e BRIEFING_CHAT_PROVIDER=none shockgraph-api:local-validation -Xmx384m -jar /app/app.jar \
 --app.news.operator.action=index --app.news.max-index-jobs=20 --app.news.embedding-budget=600
operator status -e BRIEFING_CHAT_PROVIDER=none shockgraph-api:local-validation -Xmx384m -jar /app/app.jar --app.news.operator.action=status
relative=$(basename "$run_dir")
operator capture -e BRIEFING_CHAT_PROVIDER=none shockgraph-api:local-validation -Xmx384m \
 -Dloader.main=com.fitmeet.daily.NewsCaptureMain -cp /app/app.jar org.springframework.boot.loader.launch.PropertiesLauncher \
 latest "$symbol" "/local-news/$relative/capture"
read -r manifest input < <(python3 - "$run_dir/capture/$symbol-capture.json" <<'PY'
import json,sys
d=json.load(open(sys.argv[1]));print(d['manifestSha256'],d['inputSha256'])
PY
)
operator import -e BRIEFING_CHAT_PROVIDER=none shockgraph-api:local-validation -Xmx384m -jar /app/app.jar \
 --app.daily.operator.action=import --app.daily.operator.directory="/local-news/$relative/capture" --app.daily.operator.manifest-sha256="$manifest"
operator generate shockgraph-api:local-validation -Xmx384m -jar /app/app.jar --app.daily.operator.action=generate --app.daily.operator.input-sha256="$input" --app.daily.operator.audit-directory="/local-news/$relative/model-audit"
id=$(sed -n 's/.*DAILY_RESULT_V1 publicationId=\([^ ]*\).*/\1/p' "$run_dir/generate.log" | tail -1)
[[ "$id" =~ ^[a-f0-9-]{36}$ ]]
operator inspect -e BRIEFING_CHAT_PROVIDER=none shockgraph-api:local-validation -Xmx384m -jar /app/app.jar --app.daily.operator.action=inspect --app.daily.operator.id="$id"
python3 deploy/local/render-news-review.py "$run_dir/inspect.log" "$run_dir"
"${compose[@]}" up -d --no-build --wait --wait-timeout 300 api
"${compose[@]}" exec -T api curl -fsS --max-time 10 http://127.0.0.1:18090/actuator/health > "$run_dir/health.json"
echo "LOCAL_ACTUAL_NEWS_DRAFT_CREATED symbol=$symbol id=$id review=$run_dir/review.md"
# Still REVIEW. Public API must not expose it until a separate content review/hash approval.
