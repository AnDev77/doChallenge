import json
from pathlib import Path
import unittest
from unittest.mock import Mock

import production_release as release
from ssm_probe import ProbeError

INSTANCE = 'i-00100b73b3175c390'
DIGEST = 'sha256:' + 'a' * 64
REVISION = 'b' * 40
HASH = 'c' * 64
COMMAND = '01234567-89ab-cdef-0123-456789abcdef'


def result(**changes):
    return json.dumps(dict(CommandId=COMMAND, InstanceId=INSTANCE, DocumentName=release.DOCUMENT,
                           DocumentVersion='1', Status='Success', ResponseCode=0,
                           StandardOutputContent=release.SUCCESS + '\n', StandardErrorContent='') | changes)


class ProductionReleaseTest(unittest.TestCase):
    def test_invalid_inputs_never_dispatch(self):
        for args in [('i-123;id', DIGEST, REVISION, HASH), (INSTANCE, 'latest', REVISION, HASH),
                     (INSTANCE, DIGEST, REVISION + ';id', HASH), (INSTANCE, DIGEST, REVISION, '')]:
            run = Mock()
            with self.assertRaises(ProbeError):
                release.deploy(*args, run=run)
            run.assert_not_called()

    def test_dispatch_pins_hash_version_and_waits(self):
        run = Mock(side_effect=[json.dumps({'Command': {'CommandId': COMMAND}}),
                                ProbeError('eventual consistency'), result(Status='InProgress'), result()])
        release.deploy(INSTANCE, DIGEST, REVISION, HASH, run=run, now=lambda: 0, pause=Mock())
        args = run.call_args_list[0].args
        self.assertEqual(args[args.index('--document-version') + 1], '1')
        self.assertEqual(args[args.index('--document-hash') + 1], HASH)
        self.assertEqual(json.loads(args[-1]), {'ImageDigest': [DIGEST], 'SourceRevision': [REVISION]})

    def test_rejects_wrong_identity_failed_or_extra_output(self):
        for changes in [dict(DocumentName='other'), dict(DocumentVersion='2'), dict(ResponseCode=1),
                        dict(StandardOutputContent=release.SUCCESS + '\nsecret'), dict(StandardErrorContent='secret')]:
            run = Mock(side_effect=[json.dumps({'Command': {'CommandId': COMMAND}}), result(**changes)])
            with self.assertRaises(ProbeError) as caught:
                release.deploy(INSTANCE, DIGEST, REVISION, HASH, run=run)
            self.assertNotIn('secret', str(caught.exception))

    def test_no_unbounded_retry_of_permanent_aws_errors(self):
        run = Mock(side_effect=[json.dumps({'Command': {'CommandId': COMMAND}})] + [ProbeError('denied')] * 6)
        with self.assertRaises(ProbeError):
            release.deploy(INSTANCE, DIGEST, REVISION, HASH, run=run, now=lambda: 0, pause=Mock())
        self.assertEqual(run.call_count, 7)

    def test_stack_uses_separate_permissions_and_no_candidate_runtime(self):
        stack = release.stack()
        resources = stack['Resources']
        self.assertEqual(resources['CandidateRepository']['Properties']['RepositoryName'], 'shockgraph-java')
        self.assertEqual(resources['CandidateRepository']['Properties']['ImageTagMutability'], 'IMMUTABLE')
        self.assertEqual(resources['CandidateDocument']['Properties']['Name'], release.DOCUMENT)
        for role, env in [('PublishRole', 'image-publish'), ('RunRole', 'production')]:
            props = resources[role]['Properties']
            subject = props['AssumeRolePolicyDocument']['Statement'][0]['Condition']['StringEquals']['token.actions.githubusercontent.com:sub']
            self.assertTrue(subject.endswith(':environment:' + env))
        self.assertNotIn('AWS::EC2::Instance', [v['Type'] for v in resources.values()])
        self.assertEqual(resources['CandidateRepository']['DeletionPolicy'], 'Retain')
        self.assertLess(len(json.dumps(stack).encode()), 51200)

    def test_document_embeds_approved_helper_and_compose_guard(self):
        doc = release.document()
        script = '\n'.join(doc['mainSteps'][0]['inputs']['runCommand'])
        python = script.split("SHOCKGRAPH_PINNED_PYTHON' >/dev/null 2>&1\n", 1)[1].split('\nSHOCKGRAPH_PINNED_PYTHON', 1)[0]
        compile(python, '<embedded helper>', 'exec')
        self.assertIn('hashlib.sha256(compose.read_bytes())', script)
        self.assertIn("scope['apply']", script)
        self.assertNotIn('git pull', script)
        self.assertNotIn('shockgraph-ecr-candidate', script)
        self.assertEqual(set(doc['parameters']), {'ImageDigest', 'SourceRevision'})


if __name__ == '__main__':
    unittest.main()
