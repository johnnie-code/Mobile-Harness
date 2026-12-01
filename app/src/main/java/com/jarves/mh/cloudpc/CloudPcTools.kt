package com.jarves.mh.cloudpc

import org.json.JSONObject

/** Bounded utilities executed by the existing async exec contract. Never interpolate shell input. */
object CloudPcTools {
    const val LIMIT=524288
    fun command(operation: String,args: JSONObject=JSONObject()): String {
        val payload=android.util.Base64.encodeToString(JSONObject().put("op",operation).put("args",args).toString().toByteArray(),android.util.Base64.NO_WRAP)
        val script="import base64,json; q=json.loads(base64.b64decode('$payload')); "+"exec(base64.b64decode('${android.util.Base64.encodeToString(python.toByteArray(),android.util.Base64.NO_WRAP)}'))"
        return "python3 -c '"+script.replace("'","'\\''")+"'"
    }
    private val python="""
import os, pathlib, base64, json, signal, time, shutil
op=q['op']; a=q['args']; limit=524288

def path(key='path'):
    p=pathlib.Path(a.get(key,'.')).expanduser().resolve()
    if any(s in ('.ssh','.gnupg','.aws','.config','secrets') or s.startswith('.env') or s.endswith(('.pem','.key','keystore')) for s in p.parts):
        raise ValueError('Protected secret path; use a command on the server instead')
    return p

def emit(x): print(json.dumps(x))
if op=='list':
    p=path(); entries=[]
    for n in sorted(p.iterdir(),key=lambda n:(not n.is_dir(),n.name)):
        if len(entries)>=500: raise ValueError('Directory exceeds 500 entries')
        entries.append({'name':n.name,'directory':n.is_dir(),'size':n.stat().st_size})
    emit({'path':str(p),'entries':entries})
elif op=='read':
    p=path()
    if p.stat().st_size>limit: raise ValueError('File exceeds 512 KiB')
    data=p.read_bytes()
    if len(data)>limit: raise ValueError('File exceeds 512 KiB')
    emit({'data':base64.b64encode(data).decode()})
elif op=='write':
    p=path(); data=base64.b64decode(a['data'],validate=True)
    if len(data)>limit: raise ValueError('Upload exceeds 512 KiB')
    p.write_bytes(data); emit({'written':len(data)})
elif op=='write_chunk':
    p=path(); transfer=a['transfer']
    if not transfer or any(c not in '0123456789abcdef-' for c in transfer): raise ValueError('Invalid transfer id')
    temp=p.parent/('.cloudpc-'+transfer+'.part'); data=base64.b64decode(a['data'],validate=True); offset=int(a['offset'])
    if len(data)>32768 or offset<0 or offset+len(data)>limit: raise ValueError('Upload exceeds 512 KiB or chunk limit')
    with temp.open('xb' if offset==0 else 'r+b') as f:
        f.seek(0,2)
        if f.tell()!=offset: raise ValueError('Upload offset mismatch; restart upload')
        f.write(data); f.flush(); os.fsync(f.fileno())
    if a['final']: temp.replace(p)
    emit({'written':offset+len(data),'complete':a['final']})
elif op=='rename':
    p=path(); target=path('target')
    if target.exists(): raise ValueError('Destination exists')
    p.rename(target); emit({'renamed':True})
elif op=='delete':
    p=path()
    if p.is_dir(): p.rmdir()
    else: p.unlink()
    emit({'deleted':True})
elif op=='monitor':
    def cpu():
        c=list(map(int,pathlib.Path('/proc/stat').read_text().splitlines()[0].split()[1:])); return sum(c),c[3]+c[4]
    first=cpu(); time.sleep(0.2); second=cpu(); total=second[0]-first[0]
    mem={r.split(':')[0]:int(r.split()[1])*1024 for r in pathlib.Path('/proc/meminfo').read_text().splitlines() if len(r.split())>=2}
    disk=shutil.disk_usage(os.getcwd()); processes=[]
    for p in pathlib.Path('/proc').iterdir():
        if not p.name.isdigit(): continue
        try:
            stat=p.joinpath('stat').read_text(); tail=stat[stat.rfind(')')+2:].split(); uid=p.stat().st_uid
            processes.append({'pid':int(p.name),'name':p.joinpath('comm').read_text().strip(),'rss':int(tail[21])*os.sysconf('SC_PAGE_SIZE'),'owned':uid==os.getuid(),'start':tail[19]})
        except (OSError,ValueError,IndexError): pass
    emit({'cpu_percent':round(100*(1-(second[1]-first[1])/total),1) if total else 0,'ram_used':mem['MemTotal']-mem['MemAvailable'],'ram_total':mem['MemTotal'],'disk_used':disk.used,'disk_total':disk.total,'processes':processes[:500]})
elif op=='kill':
    pid=int(a['pid']); p=pathlib.Path('/proc')/str(pid)
    if pid<=1 or p.stat().st_uid!=os.getuid(): raise ValueError('Only your own processes can be terminated')
    stat=p.joinpath('stat').read_text(); tail=stat[stat.rfind(')')+2:].split()
    if tail[19]!=a['start']: raise ValueError('Process changed; refresh monitoring')
    os.kill(pid,signal.SIGTERM); emit({'signalled':pid})
else: raise ValueError('Unknown operation')
""".trimIndent()
}
