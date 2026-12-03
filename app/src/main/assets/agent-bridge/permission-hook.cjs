'use strict';
// The app owns this private, per-run mailbox. No implicit permission is ever emitted.
const fs = require('fs');
const crypto = require('crypto');
const path = require('path');
const directory = process.env.MH_APPROVAL_DIRECTORY || '/pocket-bridge';
const session = process.env.MH_APPROVAL_SESSION || '';
let finished = false, request, response, timer, expiry;
function decide(allow) {
  if (finished) return;
  finished = true;
  clearInterval(timer); clearTimeout(expiry);
  for (const file of [request, response]) if (file) { try { fs.unlinkSync(file); } catch (_) {} }
  process.stdout.write(JSON.stringify({hookSpecificOutput:{hookEventName:'PreToolUse',permissionDecision:allow?'allow':'deny',permissionDecisionReason:allow?'Approved in kage':'Not approved in kage; ask the owner or retry from Chat'}})+'\n');
  process.exitCode = 0;
}
process.on('uncaughtException', () => decide(false));
process.on('unhandledRejection', () => decide(false));
let input = '';
process.stdin.setEncoding('utf8');
process.stdin.on('data', chunk => { input += chunk; if (Buffer.byteLength(input)>1048576) {decide(false);process.stdin.destroy();} });
process.stdin.on('error', () => decide(false));
process.stdin.on('end', () => {
  if (finished) return;
  try {
    if (!/^[a-f0-9-]{36}$/.test(session)) return decide(false);
    const payload = JSON.parse(input);
    if (typeof payload.tool_name !== 'string' || !payload.tool_name || !payload.tool_input || typeof payload.tool_input !== 'object' || Array.isArray(payload.tool_input)) return decide(false);
    const id = session + '-' + crypto.randomUUID();
    request = path.join(directory,id+'.request'); response=path.join(directory,id+'.response');
    const temporary=request+'.tmp';
    fs.writeFileSync(temporary,JSON.stringify({...payload,app_session:session}),{mode:0o600,flag:'wx'});
    fs.renameSync(temporary,request);
    timer=setInterval(() => {
      try {
        const info=fs.lstatSync(response);
        if(!info.isFile() || info.isSymbolicLink() || info.size>16)return decide(false);
        const value=fs.readFileSync(response,'utf8');
        decide(value==='allow');
      } catch (e) {if(e.code!=='ENOENT')decide(false);}
    },100);
    expiry=setTimeout(() => decide(false),240000);
  } catch (_) {decide(false);}
});
