"""Hash-pinned dispatch. Forward only validated identifiers, never the draft or provider diagnostics."""
import json
import os
from pathlib import Path
import re
import sys
import time
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from ssm_probe import ProbeError,aws_ssm,decode_response
from insight_refresh.render_document import DOCUMENT,STEP

def safe_report(raw):
    if not isinstance(raw,str) or len(raw)>8000 or not raw.startswith('INSIGHT_REFRESH_V1='):
        raise ProbeError('Unexpected refresh output; suppressed')
    lines=raw.strip().splitlines()
    if len(lines)!=1: raise ProbeError('Refresh incomplete; inspect private server records')
    try: report=json.loads(lines[0].split('=',1)[1])
    except ValueError: raise ProbeError('Invalid refresh report') from None
    if report.keys()!={'version','newDocumentVersions','results'} or report['version']!=1 or type(report['newDocumentVersions']) is not int or not 0<=report['newDocumentVersions']<=100:
        raise ProbeError('Invalid refresh report')
    if not isinstance(report['results'],list) or len(report['results'])!=2: raise ProbeError('Invalid result count')
    for symbol,item in zip(('CAMT','SPCX'),report['results']):
        if not isinstance(item,dict) or item.keys()!={'symbol','documentId','snapshotId','publicationId','contentSha256','status','findingCount'}:
            raise ProbeError('Invalid result fields')
        if item['symbol']!=symbol or item['status'] not in ('REVIEW','APPROVED') or type(item['documentId']) is not int or item['documentId']<=0 or type(item['findingCount']) is not int or item['findingCount']<0:
            raise ProbeError('Invalid refresh result')
        if not all(isinstance(item[k],str) and re.fullmatch(r'[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}',item[k]) for k in ('snapshotId','publicationId')) or not re.fullmatch('[0-9a-f]{64}',item['contentSha256']):
            raise ProbeError('Invalid result identity')
    return report

def dispatch(instance,doc_hash,run=aws_ssm,now=time.monotonic,pause=time.sleep):
    if not isinstance(instance,str) or not re.fullmatch(r'i-[0-9a-f]{17}',instance): raise ProbeError('Configure EC2_INSTANCE_ID')
    if not isinstance(doc_hash,str) or not re.fullmatch('[0-9a-f]{64}',doc_hash): raise ProbeError('Configure AWS_INSIGHT_REFRESH_DOCUMENT_SHA256')
    sent=decode_response(run('send-command','--document-name',DOCUMENT,'--document-version','1',
        '--document-hash-type','Sha256','--document-hash',doc_hash,'--instance-ids',instance,'--timeout-seconds','60'))
    command=sent.get('Command',{}).get('CommandId','')
    if not re.fullmatch(r'[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}',command): raise ProbeError('Missing command ID')
    print('Refresh SSM command: '+command,flush=True)
    deadline=now()+3450
    while now()<deadline:
        try: result=decode_response(run('get-command-invocation','--command-id',command,'--instance-id',instance,'--plugin-name',STEP))
        except ProbeError:
            pause(8);continue
        if any(result.get(k)!=v for k,v in {'CommandId':command,'InstanceId':instance,'DocumentName':DOCUMENT,'DocumentVersion':'1'}.items()): raise ProbeError('Invocation identity mismatch')
        if result.get('Status') in ('Pending','InProgress','Delayed'): pause(10);continue
        if result.get('Status')!='Success' or result.get('ResponseCode')!=0 or result.get('StandardErrorContent'):
            raise ProbeError('Refresh failed; inspect private server records before retry')
        return safe_report(result.get('StandardOutputContent'))
    raise ProbeError('Refresh timed out; inspect existing command before retry')

if __name__=='__main__':
    try: print(json.dumps(dispatch(os.environ.get('EC2_INSTANCE_ID'),os.environ.get('AWS_INSIGHT_REFRESH_DOCUMENT_SHA256')),indent=2))
    except ProbeError as error:
        print(str(error),file=sys.stderr);sys.exit(1)
