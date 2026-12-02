package com.jarves.mh.cloudpc

import kotlinx.coroutines.*
import org.json.JSONObject

/** Data-driven real Linux CLI installation and terminal launch; never a simulated chat harness. */
class CloudCliAgent(private val api: CloudPcApi, val entry: CloudCliEntry, private val workspace: String="/data/workspace") {
    private fun ensureAvailable() { check(entry.state=="available") { "${entry.name} ${entry.state}: ${entry.reason}" } }
    suspend fun inspect(): JSONObject { ensureAvailable(); return JSONObject(output(command("inspect"))) }
    suspend fun install(): JSONObject { ensureAvailable(); return JSONObject(output(command("install"),300000)) }
    suspend fun prepare(operation: (String) -> Unit) {
        prepareCloudCli(
            inspect = { inspect().optBoolean("installed") },
            install = { install(); Unit },
            operation = operation,
        )
    }
    suspend fun launch(login: Boolean): JSONObject {
        ensureAvailable()
        val status=inspect()
        check(status.optBoolean("installed") || status.optBoolean("journal")) { "${entry.name} not connected: CLI not installed. Install on Cloud PC first." }
        return JSONObject(output(command(if(login) "login" else "launch")))
    }
    fun terminalCommand(login: Boolean=false): String { ensureAvailable(); return command(if(login) "pty_login" else "pty") }
    fun command(action: String): String {
        val payload=android.util.Base64.encodeToString(JSONObject().put("entry",entry.data).put("action",action).put("workspace",workspace).toString().toByteArray(),android.util.Base64.NO_WRAP)
        val script=android.util.Base64.encodeToString(python.toByteArray(),android.util.Base64.NO_WRAP)
        return "python3 -c \"import base64,json;q=json.loads(base64.b64decode('$payload'));exec(base64.b64decode('$script'))\""
    }
    private suspend fun output(cmd: String, timeout: Long=30000): String = withContext(Dispatchers.IO) {
        val status=api.status()
        check(status.optString("state")=="ready") { "Cloud CLI not connected: Cloud PC ${status.optString("state")}; ${status.optString("last_error")}" }
        check(status.optJSONObject("features")?.optBoolean("agent_exec")==true) { "Cloud CLI requires Cloud PC agent_exec support" }
        val id=api.exec(JSONObject().put("cmd",cmd).put("cwd","/data/workspace").put("timeout_ms",timeout)).getString("job_id")
        var cursor="";val out=StringBuilder();val err=StringBuilder()
        repeat((timeout/500).toInt()+10) {
            val page=api.job(id,cursor);cursor=page.get("cursor").toString()
            check(!page.optBoolean("truncated")) { "Cloud CLI job $id output truncated; inspect Agent jobs" }
            val chunks=page.getJSONArray("chunks")
            for(i in 0 until chunks.length()) { val c=chunks.getJSONObject(i);(if(c.getString("stream")=="stdout") out else err).append(c.getString("data")) }
            check(out.length+err.length<=1048576) { "Cloud CLI job $id output exceeds 1 MiB; inspect Agent jobs" }
            if(page.getString("state") in setOf("completed","failed","cancelled")) {
                check(page.getString("state")=="completed" && page.optInt("exit_code",-1)==0) { "Cloud CLI job $id ${page.getString("state")}: ${err.toString().let { it.take(400)+it.takeLast(400) }}" }
                return@withContext out.toString()
            }
            delay(500)
        }
        error("Cloud CLI job $id still running; inspect Agent jobs. Do not reinstall blindly.")
    }
    companion object {
        private val python="""
import os,json,pathlib,shutil,subprocess,time,shlex
entry=q['entry'];action=q['action']
workspace=pathlib.Path(q['workspace'])
root=workspace/'.mobile-harness/agents'/entry['id']
home=root/'home';binary=root/entry['binary']
if action=='inspect':
    print(json.dumps({'installed':binary.exists(),'connected':False,'state':'Installed; verify account in the real terminal' if binary.exists() else 'Not connected: CLI not installed','journal':(root/'provision.sh').exists()}))
else:
    root.mkdir(parents=True,exist_ok=True);home.mkdir(mode=0o700,exist_ok=True)
    env=os.environ.copy()
    original_home=env.get('HOME','')
    if not env.get('XAUTHORITY') and original_home and (pathlib.Path(original_home)/'.Xauthority').exists(): env['XAUTHORITY']=str(pathlib.Path(original_home)/'.Xauthority')
    env['HOME']=str(home);env['AGENT_ROOT']=str(root)
    env['XDG_CONFIG_HOME']=str(home/'.config');env['XDG_DATA_HOME']=str(home/'.local/share');env['XDG_STATE_HOME']=str(home/'.local/state');env['XDG_CACHE_HOME']=str(home/'.cache')
    env['PATH']=str(root/'node_modules/.bin')+':'+str(root/'bin')+':'+str(home/'.local/bin')+':'+env.get('PATH','')
    script=root/'provision.sh'
    if action=='install':
        script.write_text('#!/bin/sh\nset -eu\numask 077\nexport AGENT_ROOT='+shlex.quote(str(root))+'\nexport HOME='+shlex.quote(str(home))+'\nif [ ! -x '+shlex.quote(str(binary))+' ]; then\n'+entry['install']+'\nfi\n')
        script.chmod(0o700)
        (root/'journal.json').write_text(json.dumps({'id':entry['id'],'entry':entry,'replay':str(script),'home':str(home)}))
        subprocess.run(['/bin/sh',str(script)],env=env,check=True)
        if not binary.exists(): raise RuntimeError('Installer finished but expected CLI binary is missing: '+str(binary))
        print(json.dumps({'installed':True,'connected':False,'state':'Installed; account state is shown by the CLI'}))
    else:
        if not script.exists(): raise RuntimeError('CLI not installed; run Install first')
        subprocess.run(['/bin/sh',str(script)],env=env,check=True)
        if not binary.exists(): raise RuntimeError('Provisioning did not restore CLI binary')
        # Reprovision from the persistent journal after a runner reset if needed.
        args=entry.get('login_args',[]) if action in ('login','pty_login') else entry.get('launch',[])
        command=[str(binary)]+args
        if not shutil.which('tmux',path=env['PATH']): raise RuntimeError('tmux is required for persistent CLI sessions; install tmux on the Cloud PC')
        name='mh-cli-'+entry['id']+('-login' if action in ('login','pty_login') else '')
        exists=subprocess.run(['tmux','has-session','-t',name],env=env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL).returncode==0
        if exists:
            dead=subprocess.run(['tmux','list-panes','-t',name,'-F','#{pane_dead}'],env=env,capture_output=True,text=True)
            if dead.returncode==0 and dead.stdout.strip()=='1':
                subprocess.run(['tmux','kill-session','-t',name],env=env,check=True);exists=False
        if not exists:
            variables=['HOME','XDG_CONFIG_HOME','XDG_DATA_HOME','XDG_STATE_HOME','XDG_CACHE_HOME','PATH']
            shell='env '+' '.join(k+'='+shlex.quote(env[k]) for k in variables)+' '+shlex.join(command)
            subprocess.run(['tmux','new-session','-d','-s',name,'-c',str(workspace),shell],env=env,check=True)
            subprocess.run(['tmux','set-option','-t',name,'remain-on-exit','on'],env=env,check=False)
        if action in ('pty','pty_login'):
            os.execvpe('tmux',['tmux','attach-session','-t',name],env)
        if not env.get('DISPLAY'):
            sockets=sorted(pathlib.Path('/tmp/.X11-unix').glob('X*'))
            if len(sockets)!=1: raise RuntimeError('Cannot identify shared desktop DISPLAY; server must export DISPLAY for agent jobs')
            env['DISPLAY']=':'+sockets[0].name[1:]
        terminal=next((shutil.which(n,path=env['PATH']) for n in ['xterm','x-terminal-emulator'] if shutil.which(n,path=env['PATH'])),None)
        if not terminal: raise RuntimeError('Desktop terminal missing; install xterm on the Cloud PC')
        log=open(root/'desktop.log','ab',buffering=0)
        p=subprocess.Popen([terminal,'-e','tmux','attach-session','-t',name],env=env,cwd=str(workspace),stdin=subprocess.DEVNULL,stdout=log,stderr=log,start_new_session=True)
        time.sleep(0.5)
        if p.poll() is not None: raise RuntimeError('Desktop terminal exited; inspect '+str(root/'desktop.log'))
        print(json.dumps({'opened':True,'surface':'desktop-terminal','session':name,'pid':p.pid,'login':action=='login'}))
""".trimIndent()
    }
}

/** A command is injected only into a new explicitly-created PTY, once across reconnects. */
internal fun cliTerminalAttachment(command: String, attached: (PcSocket)->Unit): (PcSocket)->Unit {
    var launched=false
    return {socket ->
        attached(socket)
        if(!launched) {
            check(socket.send(JSONObject().put("type","stdin").put("data",command+"\n"))) { "CLI PTY input not delivered" }
            launched=true
        }
    }
}

/** Existing installation is inspected locally on the machine before any network install. */
internal suspend fun prepareCloudCli(inspect: suspend () -> Boolean, install: suspend () -> Unit, operation: (String) -> Unit) {
    operation("Checking installation…")
    if (!inspect()) {
        operation("Installing…")
        install()
        operation("Checking the installation…")
        check(inspect()) { "Installation did not produce an executable" }
    }
}
