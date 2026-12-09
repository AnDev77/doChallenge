#!/usr/bin/env bash
set -euo pipefail
# Run from the local Ubuntu Docker environment. No production credentials are used.
repo=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$repo"
mkdir -p build
exec > >(tee build/local-validation.log) 2>&1
engine=$(docker info --format '{{.OSType}}')
test "$engine" = linux || { echo 'A local Linux Docker engine is required'; exit 1; }
python3 -B -m unittest discover -s deploy -p 'test_*refresh.py' -v
compose=(docker compose -p shockgraph-local-validation -f deploy/search/compose.yaml -f deploy/local/compose.yaml)
"${compose[@]}" config --quiet
"${compose[@]}" up -d --wait --wait-timeout 300
# Use a fixed Java/Gradle environment even when the host Ubuntu has no JDK.
docker run --rm --network host --user 0:0 --memory 3g --cpus 2 \
  -e REDIS_TEST_HOST=127.0.0.1 -e OPENSEARCH_TEST_URL=http://localhost:19200 \
  -e 'MYSQL_TEST_URL=jdbc:mysql://127.0.0.1:13306/shockgraph_local_verify?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC' \
  -v "$repo:/workspace" -v shockgraph_local_gradle_cache:/home/gradle/.gradle \
  -w /workspace gradle:8.5-jdk21 \
  bash ./gradlew test mysqlTest opensearchTest newsSystemTest bootJar --rerun-tasks --no-daemon
python3 - <<'PY'
from pathlib import Path
import xml.etree.ElementTree as ET
for task in ('test', 'mysqlTest', 'opensearchTest', 'newsSystemTest'):
    files = list(Path('build/test-results', task).glob('TEST-*.xml'))
    assert files, f'No test results for {task}'
    roots = [ET.parse(file).getroot() for file in files]
    counts = {key: sum(int(root.get(key, 0)) for root in roots)
              for key in ('tests', 'failures', 'errors', 'skipped')}
    assert counts['tests'] > 0 and counts['failures'] == counts['errors'] == counts['skipped'] == 0, counts
    print(task, counts)
PY
docker build -f deploy/Dockerfile -t shockgraph-api:local-validation .
echo LOCAL_VALIDATION_PASSED
# Preserve the isolated containers/cache for the next local run; no volume deletion.
