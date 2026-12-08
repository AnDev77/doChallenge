"""Infrastructure only: verify a private archive and launch the deployed immutable Java image."""
from __future__ import annotations
import fcntl
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import tarfile
import time
from urllib.parse import urlsplit
from urllib.request import build_opener, HTTPRedirectHandler

IMAGE = re.compile(r'941490574871\.dkr\.ecr\.us-east-2\.amazonaws\.com/shockgraph-java@sha256:[a-f0-9]{64}')
SYMBOLS = {'CAMT', 'SPCX', 'AVGO', 'QQQ', 'SPY'}
MAX_ARCHIVE = 20_000_000
MAX_UNPACKED = 220_000_000
REPORTS = Path('/home/ubuntu/shockgraph-operator-reports')
ROOT = Path('/home/ubuntu/shockgraph-news-captures')

def command(args):
    return subprocess.check_output(args, text=True, timeout=30).strip()

def worker(args, output, timeout):
    try:
        return subprocess.run(args, stdout=output, stderr=subprocess.STDOUT, timeout=timeout)
    except subprocess.TimeoutExpired:
        # This fixed name belongs only to this lock-owning job; never stop the API or another worker.
        subprocess.run(['docker', 'rm', '-f', 'shockgraph-daily-refresh'], stdout=output, stderr=subprocess.STDOUT, timeout=30)
        raise

def verified_runtime():
    image = command(['docker', 'inspect', 'deploy-api-1', '--format', '{{.Config.Image}}'])
    if not IMAGE.fullmatch(image):
        raise ValueError('Deployed ECR digest required')
    revision = command(['docker', 'image', 'inspect', image, '--format', '{{index .Config.Labels "org.opencontainers.image.revision"}}'])
    if not re.fullmatch('[a-f0-9]{40}', revision):
        raise ValueError('Deployed source revision required')
    if command(['docker', 'inspect', 'deploy-api-1', '--format', '{{.State.Health.Status}}']) != 'healthy':
        raise ValueError('API must be healthy')
    return image, revision

def allowed_url(url):
    value = urlsplit(url)
    return (value.scheme == 'https' and value.username is None and value.password is None and value.port is None
            and re.fullmatch(r'[a-f0-9]{32}\.r2\.cloudflarestorage\.com', value.hostname or '') is not None
            and re.fullmatch(r'/[a-z0-9][a-z0-9-]{1,61}[a-z0-9]/shockgraph/news/v1/captures/[a-f0-9]{64}\.tar\.gz', value.path) is not None
            and bool(value.query) and not value.fragment and len(url) <= 4096)

class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def unpack(raw, directory):
    total = 0
    seen = set()
    with tarfile.open(fileobj=io.BytesIO(raw), mode='r:gz') as archive:
        for member in archive:
            name = member.name.removeprefix('./')
            if member.isdir() and (name in ('', '.') or re.fullmatch('[a-f0-9]{2}', name)):
                continue
            if not member.isfile() or not re.fullmatch(r'(index\.json|(?:CAMT|SPCX|AVGO|QQQ|SPY)-capture\.json|[a-f0-9]{2}/[a-f0-9]{64}\.json)', name):
                raise ValueError('Archive path/type rejected')
            total += member.size
            if name in seen or len(seen) >= 1100 or member.size > 20_000_000 or total > MAX_UNPACKED:
                raise ValueError('Archive size/duplicate bound')
            seen.add(name)
            path = directory / name
            path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
            if path.is_symlink() or path.parent.is_symlink():
                raise ValueError('Archive symlink rejected')
            source = archive.extractfile(member)
            if source is None:
                raise ValueError('Archive file missing')
            data = source.read(member.size + 1)
            if len(data) != member.size:
                raise ValueError('Archive truncated')
            if path.exists():
                if path.read_bytes() != data:
                    raise ValueError('Immutable archive collision')
            else:
                with path.open('xb') as output:
                    output.write(data)
                path.chmod(0o600)
            if os.name == 'posix':
                os.chown(path.parent, 1000, 1000)
                os.chown(path, 1000, 1000)
    index_path = directory / 'index.json'
    if index_path.stat().st_size > 8000:
        raise ValueError('Archive index bound')
    index = json.loads(index_path.read_text(encoding='utf-8'))
    captures = index.get('captures')
    if index.get('version') != 1 or not isinstance(captures, list) or not 1 <= len(captures) <= 5:
        raise ValueError('Archive index invalid')
    names = set()
    for capture in captures:
        if set(capture) != {'symbol', 'manifestSha256', 'inputSha256'} or capture['symbol'] not in SYMBOLS or capture['symbol'] in names:
            raise ValueError('Archive issuer scope invalid')
        names.add(capture['symbol'])
        for key in ('manifestSha256', 'inputSha256'):
            if not re.fullmatch('[a-f0-9]{64}', capture[key]):
                raise ValueError('Archive digest invalid')
    return captures

def launch():
    os.umask(0o077)
    image, revision = verified_runtime()
    mode = os.environ.get('SSM_Mode', 'describe')
    if mode == 'describe':
        print('DAILY_RUNTIME_V1=' + json.dumps({'image': image, 'sourceRevision': revision}, separators=(',', ':')))
        return
    if mode != 'refresh' or image.rsplit('@', 1)[1] != os.environ.get('SSM_ImageDigest'):
        raise ValueError('Refresh must match the currently deployed digest')
    url, expected = os.environ.get('SSM_CaptureUrl', ''), os.environ.get('SSM_CaptureSha256', '')
    reference = os.environ.get('SSM_SourcePolicyReference', '')
    if not allowed_url(url) or not re.fullmatch('[a-f0-9]{64}', expected) or not re.fullmatch(r'[A-Za-z0-9:._/-]{1,200}', reference):
        raise ValueError('Private archive/policy scope invalid')
    with open('/run/lock/shockgraph-insight-refresh.lock', 'w') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        with build_opener(NoRedirect()).open(url, timeout=60) as response:
            raw = response.read(MAX_ARCHIVE + 1)
        if len(raw) > MAX_ARCHIVE or hashlib.sha256(raw).hexdigest() != expected:
            raise ValueError('Archive digest/size mismatch')
        ROOT.mkdir(mode=0o700, parents=True, exist_ok=True)
        if ROOT.is_symlink() or ROOT.stat().st_mode & 0o077:
            raise ValueError('Private raw directory required')
        target = ROOT / expected
        target.mkdir(mode=0o700, exist_ok=True)
        if target.is_symlink():
            raise ValueError('Private archive target must not be a symlink')
        if os.name == 'posix':
            os.chown(ROOT, 1000, 1000)
            os.chown(target, 1000, 1000)
        captures = unpack(raw, target)
        REPORTS.mkdir(mode=0o700, exist_ok=True)
        if REPORTS.is_symlink() or REPORTS.stat().st_mode & 0o077:
            raise ValueError('Private reports required')
        base = ['docker', 'run', '--rm', '--no-healthcheck', '--name', 'shockgraph-daily-refresh', '--memory', '768m', '--cpus', '1', '--user', '1000:1000', '--network', 'host',
                '--env-file', '/home/ubuntu/doChallenge/deploy/.env', '--env-file', '/home/ubuntu/.config/shockgraph/briefing.env',
                '-e', 'SPRING_PROFILES_ACTIVE=prod', '-e', 'BRIEFING_MAX_COMPLETION_TOKENS=6144',
                '-e', 'JAVA_TOOL_OPTIONS=-Xmx384m -XX:MaxMetaspaceSize=192m',
                '-e', 'APP_DAILY_ALPACA_CONTRACT_REFERENCE=' + reference,
                '-e', 'APP_DAILY_ALPACA_ALLOWED_STORAGE=true', '-e', 'APP_DAILY_ALPACA_ALLOWED_EMBEDDING=true',
                '-e', 'APP_DAILY_ALPACA_ALLOWED_LLM_TRANSFER=true', '-e', 'APP_DAILY_ALPACA_ALLOWED_PUBLIC_DISPLAY=false']
        for name, variable in [('deploy-mysql-1', 'DB_HOST'), ('deploy-redis-1', 'REDIS_HOST')]:
            address = command(['docker', 'inspect', name, '--format', '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}'])
            import ipaddress
            ipaddress.ip_address(address)
            base.extend(['-e', variable + '=' + address])
        base.extend(['-v', str(target) + ':/captures:ro', image, '--spring.main.web-application-type=none', '--app.briefing.search.endpoint=http://localhost:19200'])
        results = []
        for capture in captures:
            path = REPORTS / ('daily-' + capture['symbol'] + '-' + str(time.time_ns()) + '.log')
            with path.open('x') as output:
                imported = worker(base + ['--app.daily.operator.action=import', '--app.daily.operator.directory=/captures', '--app.daily.operator.manifest-sha256=' + capture['manifestSha256']], output, 180)
            if imported.returncode:
                raise ValueError('Daily import failed; inspect private report')
            if 'DAILY_IMPORTED_V1 inputSha256=' + capture['inputSha256'] not in path.read_text():
                raise ValueError('Imported input differs from archive index')
            with path.open('a') as output:
                generated = worker(base + ['--app.daily.operator.action=generate', '--app.daily.operator.input-sha256=' + capture['inputSha256']], output, 600)
            if generated.returncode:
                raise ValueError('Daily generation failed; inspect private report')
            line = next((line for line in reversed(path.read_text().splitlines()) if line.startswith('DAILY_RESULT_V1 ')), '')
            if not re.fullmatch(r'DAILY_RESULT_V1 publicationId=[a-f0-9-]{36} contentSha256=[a-f0-9]{64} status=(REVIEW|APPROVED)', line):
                raise ValueError('Missing bounded Java result')
            results.append({'symbol': capture['symbol'], 'inputSha256': capture['inputSha256'], 'result': line})
        print('DAILY_REFRESH_V1=' + json.dumps({'version': 1, 'results': results}, separators=(',', ':')))

if __name__ == '__main__':
    try:
        launch()
    except Exception:
        print('DAILY_REFRESH_FAILED inspect private operator reports')
        raise SystemExit(1) from None
