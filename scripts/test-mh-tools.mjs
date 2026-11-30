import http from 'node:http';
import {spawn} from 'node:child_process';
import assert from 'node:assert/strict';
const server=http.createServer((req,res)=>{
  let data='';req.on('data',c=>data+=c);req.on('end',()=>{
    if(req.headers.authorization!=='Bearer test-token') {res.writeHead(401);res.end('{}');return;}
    const rpc=JSON.parse(data);
    const output=rpc.params?.name==='failure'?{ok:false,error:{code:'INVALID_INPUT',message:'bad input'}}:{ok:true,result:[]};
    res.setHeader('Content-Type','application/json');
    res.end(JSON.stringify({jsonrpc:'2.0',id:1,result:rpc.method==='tools/list'?{tools:[{name:'nex.notes.list'}]}:{isError:!output.ok,content:[{type:'text',text:JSON.stringify(output)}]}}));
  });
});
await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(8765,'127.0.0.1',resolve);});
const run=(args,token='test-token')=>new Promise(resolve=>{
  const child=spawn(process.execPath,['app/src/main/assets/tools/mh',...args],{env:{...process.env,MH_TOOLS_TOKEN:token}});
  let stdout='',stderr='';child.stdout.on('data',c=>stdout+=c);child.stderr.on('data',c=>stderr+=c);child.on('close',code=>resolve({code,stdout,stderr,json:JSON.parse(stdout)}));
});
try {
  let r=await run(['tools']);assert.equal(r.code,0);assert.equal(r.json.result[0].name,'nex.notes.list');
  r=await run(['call','nex.notes.list','{}']);assert.equal(r.code,0);assert.equal(r.json.ok,true);
  r=await run(['call','failure','{}']);assert.equal(r.code,1);assert.equal(r.json.error.code,'INVALID_INPUT');
  r=await run(['call','test','{bad']);assert.equal(r.code,1);assert.equal(r.json.error.code,'INVALID_INPUT');
  r=await run(['tools'],'');assert.equal(r.code,1);assert.equal(r.json.error.code,'UNAUTHORIZED');
  r=await run(['tools'],'wrong');assert.equal(r.code,1);assert.equal(r.json.error.code,'UNAUTHORIZED');
  assert(!r.stdout.includes('wrong'));console.log('PASS: mh list, invoke, structured errors, malformed JSON, missing token and HTTP auth rejection');
} finally {server.close();}
