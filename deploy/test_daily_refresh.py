import ast
import base64
import io
import json
from pathlib import Path
import sys
import tarfile
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from daily_refresh.render_stack import render_document, render_stack


def runner_namespace():
    # Linux flock is exercised by the actual runner; other pure archive checks also run on Windows.
    text = Path(__file__).with_name('daily_refresh').joinpath('run.py').read_text(encoding='utf-8')
    namespace = {'__name__': 'daily_test'}
    with patch.dict(sys.modules, {'fcntl': __import__('unittest.mock', fromlist=['Mock']).Mock()}):
        exec(compile(text, '<daily-runner>', 'exec'), namespace)
    return namespace


def archive(entries):
    output = io.BytesIO()
    with tarfile.open(fileobj=output, mode='w:gz') as tar:
        for name, data, kind in entries:
            item = tarfile.TarInfo(name)
            item.type = kind
            item.size = len(data)
            tar.addfile(item, io.BytesIO(data))
    return output.getvalue()


class DailyRefreshInfrastructureTest(unittest.TestCase):
    def test_new_oidc_role_cannot_deploy_approve_or_send_arbitrary_shell(self):
        stack = render_stack()
        role = stack['Resources']['DailyRole']['Properties']
        subject = role['AssumeRolePolicyDocument']['Statement'][0]['Condition']['StringEquals']['token.actions.githubusercontent.com:sub']
        self.assertEqual(subject, 'repo:AnDev77@57936145/ShockGarph_AI@1375329491:environment:news-capture')
        statements = role['Policies'][0]['PolicyDocument']['Statement']
        actions = {action for row in statements for action in ([row['Action']] if isinstance(row['Action'], str) else row['Action'])}
        self.assertEqual(actions, {'ecr:GetAuthorizationToken', 'ecr:BatchGetImage', 'ecr:GetDownloadUrlForLayer', 'ecr:BatchCheckLayerAvailability', 'ssm:SendCommand', 'ssm:GetCommandInvocation'})
        send = next(row for row in statements if row['Action'] == 'ssm:SendCommand')
        self.assertEqual(len(send['Resource']), 2)
        self.assertNotIn('AWS-RunShellScript', json.dumps(send))

    def test_parameters_are_environment_values_and_launcher_has_no_interpolation_tokens(self):
        doc = render_document()
        for parameter in doc['parameters'].values():
            self.assertEqual(parameter['interpolationType'], 'ENV_VAR')
        command = '\n'.join(doc['mainSteps'][0]['inputs']['runCommand'])
        self.assertNotIn('{{', command)
        tree = ast.parse('\n'.join(command.splitlines()[1:-1]))
        payload = tree.body[1].value.args[0].args[0].args[0].value
        self.assertEqual(base64.b64decode(payload), Path(__file__).with_name('daily_refresh').joinpath('run.py').read_bytes())
        source = base64.b64decode(payload).decode()
        self.assertNotIn('--app.daily.operator.action=approve', source)
        self.assertNotIn('docker build', source)
        self.assertIn('APP_DAILY_ALPACA_ALLOWED_PUBLIC_DISPLAY=false', source)

    def test_only_private_r2_news_archive_urls_are_accepted(self):
        check = runner_namespace()['allowed_url']
        valid = 'https://' + 'a' * 32 + '.r2.cloudflarestorage.com/private-bucket/shockgraph/news/v1/captures/' + 'b' * 64 + '.tar.gz?X-Amz-Signature=fixture'
        self.assertTrue(check(valid))
        for bad in [valid.replace('https:', 'http:'), valid.replace('.r2.cloudflarestorage.com', '.example.com'), valid.replace('/news/', '/research/'), valid.replace('https://', 'https://user:secret@'), valid + '#fragment']:
            self.assertFalse(check(bad))

    def test_valid_archive_is_reused_without_overwriting_existing_raw_data(self):
        unpack = runner_namespace()['unpack']
        index = json.dumps({'version': 1, 'captures': [{'symbol': 'CAMT', 'manifestSha256': 'a' * 64, 'inputSha256': 'b' * 64}]}).encode()
        raw = archive([('index.json', index, tarfile.REGTYPE), ('aa/' + 'a' * 64 + '.json', b'{}', tarfile.REGTYPE)])
        with tempfile.TemporaryDirectory() as directory, patch('os.chown', create=True):
            root = Path(directory)
            self.assertEqual(unpack(raw, root)[0]['symbol'], 'CAMT')
            self.assertEqual(unpack(raw, root)[0]['symbol'], 'CAMT')
            root.joinpath('aa', 'a' * 64 + '.json').write_text('changed')
            with self.assertRaisesRegex(ValueError, 'collision'):
                unpack(raw, root)

    def test_archive_traversal_and_links_are_rejected_before_writing(self):
        unpack = runner_namespace()['unpack']
        for name, kind in [('../outside.json', tarfile.REGTYPE), ('aa/' + 'a' * 64 + '.json', tarfile.SYMTYPE), ('/absolute.json', tarfile.REGTYPE)]:
            with tempfile.TemporaryDirectory() as directory:
                with self.assertRaisesRegex(ValueError, 'path/type'):
                    unpack(archive([(name, b'', kind)]), Path(directory))


if __name__ == '__main__':
    unittest.main()
