"""One fixed daily import/generate document plus ECR-read-only OIDC. Never approval or deployment."""
import base64
import json
from pathlib import Path

DOCUMENT = 'ShockGraph-RefreshDailyV1'

def render_document():
    code = base64.b64encode(Path(__file__).with_name('run.py').read_bytes()).decode('ascii')
    launcher = "python3 - <<'SHOCKGRAPH_DAILY'\nimport base64\nexec(compile(base64.b64decode(" + repr(code) + "),'<fixed-daily-refresh>','exec'))\nSHOCKGRAPH_DAILY"
    def parameter(pattern, default=''):
        return {'type': 'String', 'default': default, 'allowedPattern': pattern, 'interpolationType': 'ENV_VAR'}
    return {'schemaVersion': '2.2', 'description': 'Read deployed digest or import verified news and generate private review drafts',
            'parameters': {'Mode': {'type': 'String', 'default': 'describe', 'allowedValues': ['describe', 'refresh'], 'interpolationType': 'ENV_VAR'},
                           'ImageDigest': parameter(r'(|sha256:[a-f0-9]{64})'),
                           'CaptureUrl': parameter(r'(|https://[a-f0-9]{32}\.r2\.cloudflarestorage\.com/[a-z0-9-]+/shockgraph/news/v1/captures/[a-f0-9]{64}\.tar\.gz\?[A-Za-z0-9%._~+=&-]+)'),
                           'CaptureSha256': parameter(r'(|[a-f0-9]{64})'),
                           'SourcePolicyReference': parameter(r'(|[A-Za-z0-9:._/-]{1,200})')},
            'mainSteps': [{'action': 'aws:runShellScript', 'name': 'refreshDaily', 'inputs': {'timeoutSeconds': '4200', 'runCommand': launcher.splitlines()}}]}

def render_stack():
    sub = lambda value: {'Fn::Sub': value}
    statements = [
        {'Effect': 'Allow', 'Action': 'ecr:GetAuthorizationToken', 'Resource': '*'},
        {'Effect': 'Allow', 'Action': ['ecr:BatchGetImage', 'ecr:GetDownloadUrlForLayer', 'ecr:BatchCheckLayerAvailability'],
         'Resource': sub('arn:${AWS::Partition}:ecr:${AWS::Region}:${AWS::AccountId}:repository/shockgraph-java')},
        {'Effect': 'Allow', 'Action': 'ssm:SendCommand', 'Resource': [sub('arn:${AWS::Partition}:ssm:${AWS::Region}:${AWS::AccountId}:document/${DailyDocument}'),
             sub('arn:${AWS::Partition}:ec2:${AWS::Region}:${AWS::AccountId}:instance/${InstanceId}')]},
        {'Effect': 'Allow', 'Action': 'ssm:GetCommandInvocation', 'Resource': '*', 'Condition': {'StringEquals': {'aws:RequestedRegion': {'Ref': 'AWS::Region'}}}},
    ]
    trust = {'Version': '2012-10-17', 'Statement': [{'Effect': 'Allow', 'Principal': {'Federated': sub('arn:${AWS::Partition}:iam::${AWS::AccountId}:oidc-provider/token.actions.githubusercontent.com')},
             'Action': 'sts:AssumeRoleWithWebIdentity', 'Condition': {'StringEquals': {'token.actions.githubusercontent.com:aud': 'sts.amazonaws.com',
             'token.actions.githubusercontent.com:sub': 'repo:AnDev77@57936145/ShockGarph_AI@1375329491:environment:news-capture'}}}]}
    return {'AWSTemplateFormatVersion': '2010-09-09', 'Description': 'Read verified ECR image, import private Alpaca archive, generate review drafts only',
            'Parameters': {'InstanceId': {'Type': 'AWS::EC2::Instance::Id'}},
            'Resources': {'DailyDocument': {'Type': 'AWS::SSM::Document', 'Properties': {'Name': DOCUMENT, 'DocumentType': 'Command', 'DocumentFormat': 'JSON', 'TargetType': '/AWS::EC2::Instance', 'Content': render_document()}},
                          'DailyRole': {'Type': 'AWS::IAM::Role', 'Properties': {'MaxSessionDuration': 7200, 'AssumeRolePolicyDocument': trust, 'Policies': [{'PolicyName': 'fixed-news-refresh', 'PolicyDocument': {'Version': '2012-10-17', 'Statement': statements}}]}}},
            'Outputs': {'RunRoleArn': {'Value': {'Fn::GetAtt': ['DailyRole', 'Arn']}}, 'DocumentName': {'Value': {'Ref': 'DailyDocument'}}}}

if __name__ == '__main__':
    print(json.dumps(render_stack(), indent=2))
