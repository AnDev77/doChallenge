"""Fixed no-parameter SSM document, separate from the existing production deployment role."""
import base64
import json
from pathlib import Path
DOCUMENT='ShockGraph-RefreshInsightsV1'
STEP='refreshInsights'
def render():
    source=Path(__file__).with_name('run.py').read_text(encoding='utf-8').encode('utf-8')
    # SSM interpolates double braces before launching the shell. Keep Docker's
    # Go templates inside the reviewed fixed payload, rather than SSM parameters.
    encoded=base64.b64encode(source).decode('ascii')
    launcher="import base64\nexec(compile(base64.b64decode("+repr(encoded)+"), '<fixed-insight-refresh>', 'exec'))"
    return {'schemaVersion':'2.2','description':'Run deployed Java CAMT/SPCX collection and review draft pipeline; never approve',
        'mainSteps':[{'action':'aws:runShellScript','name':STEP,'inputs':{'timeoutSeconds':'3400',
        'runCommand':("python3 - <<'SHOCKGRAPH_INSIGHT_REFRESH'\n"+launcher+"\nSHOCKGRAPH_INSIGHT_REFRESH\n").splitlines()}}]}
if __name__=='__main__': print(json.dumps(render(),indent=2))
