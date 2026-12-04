#!/usr/bin/env python3
"""Exercise the shipped Node hook on the host; no Claude/model/device claim."""
import json, os, pathlib, subprocess, tempfile, time, uuid
ROOT=pathlib.Path(__file__).resolve().parents[2]
HOOK=ROOT/'app/src/main/assets/agent-bridge/permission-hook.cjs'
results=[]
def run_case(name, payload, answer=None, missing_session=False, symlink=False):
    with tempfile.TemporaryDirectory(prefix='mh-permission-') as folder:
        session=str(uuid.uuid4())
        env={**os.environ,'MH_APPROVAL_SESSION':'' if missing_session else session,'MH_APPROVAL_DIRECTORY':folder}
        process=subprocess.Popen(['node',str(HOOK)],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE,env=env,text=True)
        process.stdin.write(payload);process.stdin.close();process.stdin=None
        if answer is not None:
            deadline=time.monotonic()+5
            request=None
            while time.monotonic()<deadline:
                requests=list(pathlib.Path(folder).glob('*.request'))
                if requests:request=requests[0];break
                if process.poll() is not None:break
                time.sleep(.02)
            assert request is not None,name
            body=json.loads(request.read_text())
            assert body['app_session']==session
            assert request.stat().st_mode & 0o777 == 0o600
            response=request.with_suffix('.response')
            if symlink:
                target=pathlib.Path(folder)/'not-a-reply';target.write_text(answer);response.symlink_to(target)
            else:
                temporary=response.with_suffix('.tmp');temporary.write_text(answer);temporary.replace(response)
        out,err=process.communicate(timeout=8)
        assert process.returncode==0,(name,process.returncode)
        decision=json.loads(out)['hookSpecificOutput']
        assert decision['hookEventName']=='PreToolUse'
        expected='allow' if answer=='allow' and not symlink else 'deny'
        assert decision['permissionDecision']==expected,(name,out)
        assert not list(pathlib.Path(folder).glob('*.request'))
        assert not list(pathlib.Path(folder).glob('*.response'))
        assert not err,name
        results.append({'case':name,'decision':expected,'passed':True})
valid=json.dumps({'tool_name':'Bash','tool_input':{'command':'git status'}})
run_case('explicit allow',valid,'allow')
run_case('explicit deny',valid,'deny')
run_case('unknown response denied',valid,'maybe')
run_case('symlink response denied',valid,'allow',symlink=True)
run_case('oversized response denied',valid,'a'*17)
run_case('invalid input denied','not JSON')
run_case('missing run identity denied',valid,missing_session=True)
run_case('non-object tool input denied',json.dumps({'tool_name':'Bash','tool_input':[]}))
run_case('oversized input denied','x'*1048577)
print(json.dumps({'scope':'Host Node hook/mailbox only; no native Claude, model or Android execution','tests':len(results),'failures':0,'results':results},indent=2))
