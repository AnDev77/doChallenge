import ast
import base64
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock
sys.path.insert(0,str(Path(__file__).resolve().parent))
from insight_refresh.send import safe_report,dispatch,ProbeError
from insight_refresh.render_document import render,DOCUMENT
from insight_refresh.render_stack import render_stack

def report():
    return {'version':1,'newDocumentVersions':0,'results':[{'symbol':s,'documentId':i,'snapshotId':'a'*8+'-'+('b'*4+'-')*3+'c'*12,
        'publicationId':'d'*8+'-'+('e'*4+'-')*3+'f'*12,'contentSha256':'1'*64,'status':'REVIEW','findingCount':0}
        for s,i in [('CAMT',2),('SPCX',7)]]}

class RefreshInfrastructureTest(unittest.TestCase):
    def test_fixed_launcher_preserves_source_without_ssm_parameter_interpolation(self):
        commands=render()['mainSteps'][0]['inputs']['runCommand']
        self.assertNotIn('{{', '\n'.join(commands))
        self.assertNotIn('}}', '\n'.join(commands))
        launcher=ast.parse('\n'.join(commands[1:-1]))
        call=launcher.body[1].value.args[0]
        self.assertEqual(call.func.id,'compile')
        encoded=call.args[0].args[0].value
        original=Path(__file__).with_name('insight_refresh').joinpath('run.py').read_text(encoding='utf-8').encode('utf-8')
        self.assertEqual(base64.b64decode(encoded,validate=True),original)
        compile(base64.b64decode(encoded),'<fixed-insight-refresh>','exec')

    def test_no_draft_or_unknown_fields_are_forwarded(self):
        data=report()
        self.assertEqual(data,safe_report('INSIGHT_REFRESH_V1='+json.dumps(data)))
        data['results'][0]['draft']='must stay private'
        with self.assertRaises(ProbeError): safe_report('INSIGHT_REFRESH_V1='+json.dumps(data))
    def test_failed_or_malformed_output_is_suppressed(self):
        for raw in ['secret','INSIGHT_REFRESH_FAILED_V1','INSIGHT_REFRESH_V1={}','INSIGHT_REFRESH_V1='+json.dumps(report())+'\nINSIGHT_REFRESH_FAILED_V1']:
            with self.assertRaises(ProbeError): safe_report(raw)
    def test_oidc_cannot_deploy_or_send_arbitrary_shell(self):
        stack=render_stack(); role=stack['Resources']['IngestRole']['Properties']
        subject=role['AssumeRolePolicyDocument']['Statement'][0]['Condition']['StringEquals']['token.actions.githubusercontent.com:sub']
        self.assertTrue(subject.endswith(':environment:ec2-insight-refresh'))
        permissions=role['Policies'][0]['PolicyDocument']['Statement']
        self.assertEqual(permissions[0]['Action'],'ssm:SendCommand')
        self.assertEqual(len(permissions[0]['Resource']),2)
        self.assertNotIn('parameters',render())
        self.assertEqual(stack['Resources']['IngestDocument']['Properties']['Name'],DOCUMENT)
        source=Path(__file__).with_name('insight_refresh').joinpath('run.py').read_text()
        self.assertIn('--app.insight.refresh=true',source)
        self.assertNotIn('operator.action=approve',source)
        self.assertNotIn('docker build',source)
        self.assertIn('--no-healthcheck',source)
    def test_dispatch_pins_document_hash_and_rejects_foreign_invocation(self):
        command='a'*8+'-'+('b'*4+'-')*3+'c'*12
        run=Mock(side_effect=[json.dumps({'Command':{'CommandId':command}}),json.dumps({'CommandId':command,'InstanceId':'i-'+'1'*17,'DocumentName':'AWS-RunShellScript','DocumentVersion':'1'})])
        with self.assertRaises(ProbeError):dispatch('i-'+'1'*17,'1'*64,run=run)
        sent=run.call_args_list[0].args
        self.assertIn('--document-hash',sent)
        self.assertIn(DOCUMENT,sent)
    def test_workflow_matches_deployment_name_and_is_disabled_until_configured(self):
        workflows=Path(__file__).resolve().parents[1]/'.github/workflows'
        name=next(line[6:] for line in (workflows/'production-deploy.yml').read_text().splitlines() if line.startswith('name: '))
        refresh=(workflows/'insight-refresh.yml').read_text()
        self.assertIn("workflows: ['"+name+"']",refresh)
        self.assertIn("vars.INSIGHT_REFRESH_ENABLED == 'true'",refresh)
        self.assertIn("github.event.workflow_run.conclusion == 'success'",refresh)

if __name__=='__main__':unittest.main()
