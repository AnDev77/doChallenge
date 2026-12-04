"""Fixed no-parameter SSM document, separate from the existing production deployment role."""
import json
from pathlib import Path
DOCUMENT='ShockGraph-RefreshInsightsV1'
STEP='refreshInsights'
def render():
    source=Path(__file__).with_name('run.py').read_text(encoding='utf-8')
    return {'schemaVersion':'2.2','description':'Run deployed Java CAMT/SPCX collection and review draft pipeline; never approve',
        'mainSteps':[{'action':'aws:runShellScript','name':STEP,'inputs':{'timeoutSeconds':'3400',
        'runCommand':("python3 - <<'SHOCKGRAPH_INSIGHT_REFRESH'\n"+source+"\nSHOCKGRAPH_INSIGHT_REFRESH\n").splitlines()}}]}
if __name__=='__main__': print(json.dumps(render(),indent=2))
