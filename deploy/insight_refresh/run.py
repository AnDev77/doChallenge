"""Infrastructure launcher only: execute the already deployed immutable Java image, never build source."""
import fcntl
import json
import os
from pathlib import Path
import re
import subprocess
import time

REPORTS = Path('/home/ubuntu/shockgraph-operator-reports')
IMAGE = re.compile(r'941490574871\.dkr\.ecr\.us-east-2\.amazonaws\.com/shockgraph-java@sha256:[0-9a-f]{64}')


def command(args):
    return subprocess.check_output(args, text=True, timeout=30).strip()


def launch():
    os.umask(0o077)
    # Shares one lock/name across schedule, dispatch and release-triggered runs.
    with open('/run/lock/shockgraph-insight-refresh.lock', 'w') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        image = command(['docker', 'inspect', 'deploy-api-1', '--format', '{{.Config.Image}}'])
        if not IMAGE.fullmatch(image):
            raise ValueError('API must run a verified ECR digest')
        healthy = command(['docker', 'inspect', 'deploy-api-1', '--format', '{{.State.Health.Status}}'])
        if healthy != 'healthy':
            raise ValueError('API is not healthy')
        revision = command(['docker', 'image', 'inspect', image, '--format', '{{index .Config.Labels "org.opencontainers.image.revision"}}'])
        if not re.fullmatch('[0-9a-f]{40}', revision):
            raise ValueError('Missing source revision label')
        args = ['docker', 'run', '--rm', '--name', 'shockgraph-insight-refresh', '--no-healthcheck',
                '--memory', '768m', '--cpus', '1', '--user', '1000:1000', '--network', 'host',
                '--env-file', '/home/ubuntu/doChallenge/deploy/.env',
                '--env-file', '/home/ubuntu/.config/shockgraph/briefing.env',
                '-e', 'SPRING_PROFILES_ACTIVE=prod', '-e', 'BRIEFING_MAX_COMPLETION_TOKENS=4096',
                '-e', 'JAVA_TOOL_OPTIONS=-Xmx384m -XX:MaxMetaspaceSize=192m',
                '-e', 'BRIEFING_RAW_DIRECTORY=/raw']
        for name, variable in [('deploy-mysql-1','DB_HOST'),('deploy-redis-1','REDIS_HOST')]:
            address=command(['docker','inspect',name,'--format','{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}'])
            import ipaddress
            ipaddress.ip_address(address)
            args.extend(['-e',variable+'='+address])
        args.extend(['-v','/home/ubuntu/shockgraph-sec-filings:/raw',image,
                     '--spring.main.web-application-type=none','--app.insight.refresh=true',
                     '--app.briefing.search.endpoint=http://localhost:19200'])
        REPORTS.mkdir(mode=0o700, exist_ok=True)
        if REPORTS.is_symlink() or REPORTS.stat().st_mode & 0o077:
            raise ValueError('Reports require a private directory')
        path=REPORTS / ('refresh-'+str(time.time_ns())+'.log')
        with path.open('x') as output:
            result=subprocess.run(args,stdout=output,stderr=subprocess.STDOUT,timeout=3300)
        # A bounded whitelist report is the only material allowed into public CI logs.
        report=None
        with path.open() as source:
            for line in source:
                if line.startswith('INSIGHT_REFRESH_V1='):
                    candidate=line.strip()
                    if len(candidate)>8000:
                        raise ValueError('Oversized report')
                    report=json.loads(candidate.split('=',1)[1])
        if report is None:
            raise ValueError('No refresh report; inspect private host log')
        print('INSIGHT_REFRESH_V1='+json.dumps(report,separators=(',',':')),flush=True)
        if result.returncode:
            raise ValueError('Refresh incomplete')


if __name__ == '__main__':
    try:
        launch()
    except Exception:
        # Never forward subprocess/provider output, env values or rejected drafts.
        print('INSIGHT_REFRESH_FAILED_V1',flush=True)
        raise SystemExit(1)
