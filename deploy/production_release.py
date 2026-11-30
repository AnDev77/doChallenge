"""Pinned production SSM release and first-time infrastructure; no candidate stack."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import sys
import time

from ssm_probe import ProbeError, aws_ssm, decode_response

ROOT = Path(__file__).resolve().parents[1]
DOCUMENT = 'ShockGraph-DeployProductionV1'
STEP = 'deployProduction'
SUCCESS = 'PRODUCTION_API_HEALTHY_V1'
REPOSITORY = 'shockgraph-java'


def document():
    source = (ROOT / 'deploy/image_release.py').read_text(encoding='utf-8')
    compose = (ROOT / 'deploy/compose.yaml').read_bytes()
    # Execute the reviewed embedded helper, never a mutable helper from the host.
    body = '''import hashlib, os
from pathlib import Path
root = Path('/home/ubuntu/doChallenge')
compose = root / 'deploy/compose.yaml'
if compose.is_symlink() or hashlib.sha256(compose.read_bytes()).hexdigest() != COMPOSE_HASH:
    raise RuntimeError('Install the approved production Compose before deployment')
scope = {'__name__': 'pinned_release', '__file__': str(root / 'deploy/image_release.py')}
exec(compile(SOURCE, scope['__file__'], 'exec'), scope)
digest, revision = os.environ['SSM_ImageDigest'], os.environ['SSM_SourceRevision']
import re
if not re.fullmatch(r'sha256:[0-9a-f]{64}', digest) or not re.fullmatch(r'[0-9a-f]{40}', revision):
    raise ValueError('Invalid release')
account = scope['run'](['aws', 'sts', 'get-caller-identity', '--query', 'Account', '--output', 'text']).strip()
if not re.fullmatch(r'[0-9]{12}', account):
    raise ValueError('Invalid account')
image = account + '.dkr.ecr.us-east-2.amazonaws.com/shockgraph-java@' + digest
scope['apply']({'version': 1, 'image': image, 'revision': revision, 'platform': 'linux/amd64'})
'''
    python = 'COMPOSE_HASH = ' + repr(hashlib.sha256(compose).hexdigest()) + '\n'
    python += 'SOURCE = ' + repr(source) + '\n' + body
    script = ("set -eu\numask 077\nexport PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin\n"
              "export AWS_DEFAULT_REGION=us-east-2 AWS_PAGER=''\n"
              "unset DOCKER_HOST DOCKER_CONTEXT COMPOSE_FILE COMPOSE_PROJECT_NAME COMPOSE_ENV_FILES\n"
              "if python3 - <<'SHOCKGRAPH_PINNED_PYTHON' >/dev/null 2>&1\n" + python +
              "SHOCKGRAPH_PINNED_PYTHON\nthen\n  echo " + SUCCESS +
              "\nelse\n  echo PRODUCTION_RELEASE_FAILED_V1\n  exit 1\nfi\n")
    return {'schemaVersion': '2.2', 'description': 'Apply one immutable image to the existing production API.',
            'parameters': {key: {'type': 'String', 'interpolationType': 'ENV_VAR', 'allowedPattern': pattern}
                           for key, pattern in [('ImageDigest', '^sha256:[0-9a-f]{64}$'),
                                                ('SourceRevision', '^[0-9a-f]{40}$')]},
            'mainSteps': [{'action': 'aws:runShellScript', 'name': STEP,
                           'inputs': {'timeoutSeconds': '900', 'runCommand': script.splitlines()}}]}


def stack():
    # Reuse the reviewed OIDC/IAM construction; no candidate EC2 resources are created.
    spec = importlib.util.spec_from_file_location('candidate_stack', ROOT / 'deploy/candidate/render_stack.py')
    module = importlib.util.module_from_spec(spec)
    sys.path.insert(0, str(ROOT / 'deploy/candidate'))
    try:
        spec.loader.exec_module(module)
        result = module.render_stack()
    finally:
        sys.path.pop(0)
    resources = result['Resources']
    resources['CandidateRepository']['Properties']['RepositoryName'] = REPOSITORY
    resources['CandidateDocument']['Properties']['Name'] = DOCUMENT
    resources['CandidateDocument']['Properties']['Content'] = document()
    resources['CandidatePullPolicy']['Properties']['PolicyName'] = 'shockgraph-production-ecr-pull'
    statements = resources['PublishRole']['Properties']['Policies'][0]['PolicyDocument']['Statement']
    statements[1]['Action'].append('ecr:DescribeRepositories')
    for role, environment in [('PublishRole', 'image-publish'), ('RunRole', 'production')]:
        trust = resources[role]['Properties']['AssumeRolePolicyDocument']['Statement'][0]
        trust['Condition']['StringEquals']['token.actions.githubusercontent.com:sub'] = (
            'repo:AnDev77@57936145/doChallenge@1307624804:environment:' + environment)
    result['Description'] = 'ShockGraph image registry and fixed production release permission.'
    return result


def deploy(instance, digest, revision, doc_hash, run=aws_ssm, now=time.monotonic, pause=time.sleep):
    for value, pattern in [(instance, r'i-(?:[a-f0-9]{8}|[a-f0-9]{17})'),
                           (digest, r'sha256:[a-f0-9]{64}'), (revision, r'[a-f0-9]{40}'),
                           (doc_hash, r'[a-fA-F0-9]{64}')]:
        if not re.fullmatch(pattern, value):
            raise ProbeError('Invalid production release input.')
    sent = decode_response(run('send-command', '--document-name', DOCUMENT, '--document-version', '1',
                               '--document-hash-type', 'Sha256', '--document-hash', doc_hash,
                               '--instance-ids', instance, '--timeout-seconds', '60', '--parameters',
                               json.dumps({'ImageDigest': [digest], 'SourceRevision': [revision]})))
    command = sent.get('Command', {}).get('CommandId')
    if not isinstance(command, str) or not re.fullmatch(r'[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}', command):
        raise ProbeError('SSM returned no valid command ID.')
    print('SSM command: ' + command)
    deadline = now() + 960
    attempts = 0
    while now() < deadline:
        try:
            result = decode_response(run('get-command-invocation', '--command-id', command,
                                         '--instance-id', instance, '--plugin-name', STEP))
        except ProbeError:
            if attempts >= 5:
                raise
            attempts += 1
            pause(5)
            continue
        expected = {'CommandId': command, 'InstanceId': instance, 'DocumentName': DOCUMENT, 'DocumentVersion': '1'}
        if any(result.get(k) != v for k, v in expected.items()):
            raise ProbeError('Unexpected production invocation identity.')
        if result.get('Status') in {'Pending', 'InProgress', 'Delayed', 'Cancelling'}:
            pause(8)
            continue
        if (result.get('Status') == 'Success' and result.get('ResponseCode') == 0
                and result.get('StandardOutputContent') in (SUCCESS, SUCCESS + '\n')
                and not result.get('StandardErrorContent')):
            return
        raise ProbeError('Production release failed; inspect EC2 release history and current health before retrying.')
    raise ProbeError('SSM wait timed out; check command completion before retrying.')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    sub.add_parser('stack')
    release = sub.add_parser('deploy')
    for arg in ('instance', 'digest', 'revision', 'document-hash'):
        release.add_argument('--' + arg, required=True)
    args = parser.parse_args()
    if args.command == 'stack':
        print(json.dumps(stack(), indent=2))
    else:
        try:
            deploy(args.instance, args.digest, args.revision, args.document_hash)
        except ProbeError as error:
            print(str(error), file=sys.stderr)
            return 1
        print('Production API healthy; public HTTPS check follows separately.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
