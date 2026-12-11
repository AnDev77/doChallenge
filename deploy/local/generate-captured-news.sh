#!/usr/bin/env bash
set -euo pipefail
# Generate from an already imported, hash-verified local capture. No collection/approval/remote actions.
repo=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$repo"
umask 077
state="$repo/deploy/runtime/local-news"
run_dir=$(realpath -e -- "${1:?existing private capture run directory required}")
[[ "$run_dir" == "$state/"* ]] || { echo LOCAL_CAPTURE_PATH_REJECTED;exit 2; }
relative=$(basename "$run_dir")
read -r symbol input < <(python3 - "$run_dir" <<'PY'
from pathlib import Path
import json,sys,hashlib,re
p=Path(sys.argv[1]);files=list((p/'capture').glob('*-capture.json'));assert len(files)==1
m=json.loads(files[0].read_text());h=m['manifestSha256'];assert re.fullmatch('[a-f0-9]{64}',h)
f=p/'capture'/h[:2]/(h+'.json');assert hashlib.sha256(f.read_bytes()).hexdigest()==h
body=json.loads(f.read_text());assert body['inputSha256']==m['inputSha256'] and body['fixture'] is False
assert m['symbol'] in ('CAMT','SPCX','AVGO','QQQ','SPY') and re.fullmatch('[a-f0-9]{64}',m['inputSha256'])
print(m['symbol'],m['inputSha256'])
PY
)
[[ "$input" =~ ^[a-f0-9]{64}$ ]]
stamp=$(date -u +%Y%m%dT%H%M%SZ)
mkdir -p "$run_dir/model-audit-$stamp"
feedback=()
if [[ -f "$run_dir/review-feedback.json" ]]; then
 cp -- "$run_dir/review-feedback.json" "$run_dir/model-audit-$stamp/review-feedback.json"
 feedback=("--app.daily.operator.feedback-file=/local-news/$relative/model-audit-$stamp/review-feedback.json")
fi
base=(docker run --rm --network host --no-healthcheck --memory 768m --cpus 1 --user "$(id -u):$(id -g)"
 --env-file .env.local-news --env-file deploy/runtime/local-news/database.env
 -e SPRING_PROFILES_ACTIVE=prod -e SPRING_MAIN_WEB_APPLICATION_TYPE=none
 -e 'SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:13326/shockgraph_news_local_actual?serverTimezone=UTC&characterEncoding=UTF-8'
 -e DB_USER=sg_local_news -e REDIS_HOST=127.0.0.1 -e SPRING_DATA_REDIS_PORT=16389
 -e MANAGEMENT_HEALTH_MAIL_ENABLED=false -e APP_NEWS_ENABLED=true
 -e APP_DAILY_NEWS_SOURCE=incremental -e APP_BRIEFING_SEARCH_ENDPOINT=http://127.0.0.1:19200
 -v "$state:/local-news" --entrypoint java)
if ! "${base[@]}" shockgraph-api:local-validation -Xmx384m -jar /app/app.jar \
 --app.daily.operator.action=generate --app.daily.operator.input-sha256="$input" \
 --app.daily.operator.audit-directory="/local-news/$relative/model-audit-$stamp" "${feedback[@]}" > "$run_dir/generate-$stamp.log" 2>&1;then
 echo "LOCAL_SAME_CAPTURE_FAILED privateLog=$run_dir/generate-$stamp.log";exit 1
fi
id=$(sed -n 's/.*DAILY_RESULT_V1 publicationId=\([^ ]*\).*/\1/p' "$run_dir/generate-$stamp.log" | tail -1)
[[ "$id" =~ ^[a-f0-9-]{36}$ ]]
"${base[@]}" -e BRIEFING_CHAT_PROVIDER=none shockgraph-api:local-validation -Xmx384m -jar /app/app.jar \
 --app.daily.operator.action=inspect --app.daily.operator.id="$id" > "$run_dir/inspect.log" 2>&1
python3 deploy/local/render-news-review.py "$run_dir/inspect.log" "$run_dir"
python3 deploy/local/audit-news-numbers.py "$run_dir"
echo "LOCAL_SAME_CAPTURE_DRAFT_CREATED symbol=$symbol id=$id review=$run_dir/review.md"
