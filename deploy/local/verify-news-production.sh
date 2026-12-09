#!/usr/bin/env bash
set -euo pipefail
repo=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$repo"
mkdir -p build
exec > >(tee build/news-production-validation.log) 2>&1
umask 077
settings="$repo/build/news-production.env"
if [[ ! -f "$settings" ]]; then
  python3 - "$settings" <<'PY'
from pathlib import Path
import secrets, sys
Path(sys.argv[1]).write_text(''.join(f'{key}={secrets.token_hex(32)}\n' for key in ('DB_PASSWORD','MYSQL_ROOT_PASSWORD','JWT_SECRET')))
PY
fi
chmod 600 "$settings"
compose=(docker compose -p shockgraph-news-prod-local --env-file "$settings" -f deploy/local/news-production.yaml)
"${compose[@]}" config --quiet
python3 - <<'PY'
from pathlib import Path
from zipfile import ZipFile
jars=[p for p in Path('build/libs').glob('*.jar') if not p.name.endswith('-plain.jar')]
assert len(jars)==1
with ZipFile(jars[0]) as jar:
    names=jar.namelist()
    assert 'BOOT-INF/classes/com/fitmeet/daily/ingestion/NewsRepository.class' in names
    assert not any('NewsProductionAcceptanceMain' in n or 'NewsFixtures' in n for n in names)
import shutil
relative=Path('com/fitmeet/daily/ingestion')
source=Path('build/classes/java/test')/relative
target=Path('build/news-acceptance-classes')/relative
target.mkdir(parents=True,exist_ok=True)
for item in source.glob('*.class'):
    if item.name.startswith(('NewsFixtures','NewsProductionAcceptanceMain')):
        shutil.copy2(item,target/item.name)
assert (target/'NewsProductionAcceptanceMain.class').exists()
assert all(p.name.startswith(('NewsFixtures','NewsProductionAcceptanceMain')) for p in Path('build/news-acceptance-classes').rglob('*.class'))
PY
"${compose[@]}" up -d --no-build --wait --wait-timeout 300
"${compose[@]}" exec -T api curl -fsS --max-time 10 http://127.0.0.1:18080/actuator/health |
  python3 -c 'import json,sys; assert json.load(sys.stdin)["status"]=="UP"'
set -a
source "$settings"
set +a
# Test entry point/classes are mounted only here and are absent from the delivered application JAR.
docker run --rm --network host --no-healthcheck --memory 768m --cpus 1 \
  -e SPRING_PROFILES_ACTIVE=prod -e SPRING_MAIN_WEB_APPLICATION_TYPE=none \
  -e 'SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:13316/shockgraph_news_acceptance?serverTimezone=UTC&characterEncoding=UTF-8' \
  -e DB_USER=sg_acceptance -e DB_PASSWORD -e JWT_SECRET \
  -e REDIS_HOST=127.0.0.1 -e SPRING_DATA_REDIS_PORT=16379 -e MANAGEMENT_HEALTH_MAIL_ENABLED=false \
  -e APP_DAILY_ALPACA_CONTRACT_REFERENCE=synthetic-news-local-only \
  -e APP_DAILY_ALPACA_ALLOWED_STORAGE=true -e APP_DAILY_ALPACA_ALLOWED_EMBEDDING=true \
  -e APP_DAILY_ALPACA_ALLOWED_PUBLIC_DISPLAY=false \
  -v "$repo/build/news-acceptance-classes:/acceptance:ro" \
  --entrypoint java shockgraph-api:local-validation -Xmx384m \
  -Dloader.main=com.fitmeet.daily.ingestion.NewsProductionAcceptanceMain -Dloader.path=/acceptance \
  -cp /app/app.jar org.springframework.boot.loader.launch.PropertiesLauncher
for symbol in CAMT SPCX; do
  "${compose[@]}" exec -T api curl -fsS --max-time 10 "http://127.0.0.1:18080/api/v1/daily-briefings/$symbol" |
    python3 -c 'import json,sys; data=json.load(sys.stdin); assert data["status"]=="UNAVAILABLE" and data["briefing"] is None'
done
code=$("${compose[@]}" exec -T api curl -sS -o /dev/null -w '%{http_code}' --max-time 10 -X POST http://127.0.0.1:18080/api/v1/daily-briefings/CAMT)
[[ "$code" = 401 || "$code" = 403 ]]
"${compose[@]}" exec -T api curl -fsS --max-time 10 -D - -o /dev/null \
 -H 'Origin: https://shockgraph-web.vercel.app' http://127.0.0.1:18080/api/v1/daily-briefings/CAMT > build/news-production-cors.headers
python3 - <<'PY'
from pathlib import Path
headers=Path('build/news-production-cors.headers').read_text().lower()
assert 'access-control-allow-origin: https://shockgraph-web.vercel.app' in headers
PY
"${compose[@]}" ps --format json > build/news-production-containers.json
echo WSL_NEWS_PRODUCTION_PROFILE_PASSED
# Keep the isolated data/containers for inspection. No production keys, AWS operations or volume deletion.
