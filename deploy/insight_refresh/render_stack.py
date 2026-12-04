"""Dedicated OIDC environment and fixed SSM document; no arbitrary shell/deploy/approval permission."""
import json
import sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from camt_ingest.render_stack import render_stack as base
from insight_refresh.render_document import DOCUMENT,render
def render_stack():
    stack=base()
    stack['Description']='CAMT/SPCX review draft refresh only, using the currently deployed immutable image'
    resources=stack['Resources']
    resources['IngestDocument']['Properties'].update(Name=DOCUMENT,Content=render())
    role=resources['IngestRole']['Properties']
    role['AssumeRolePolicyDocument']['Statement'][0]['Condition']['StringEquals']['token.actions.githubusercontent.com:sub']='repo:AnDev77@57936145/doChallenge@1307624804:environment:ec2-insight-refresh'
    role['Policies'][0]['PolicyName']='insight-refresh-fixed-document'
    return stack
if __name__=='__main__': print(json.dumps(render_stack(),indent=2))
