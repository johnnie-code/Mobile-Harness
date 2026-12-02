#!/usr/bin/env python3
"""Two real official MiMo servers, shared application home, distinct cwd/auth/session.
No model request, no Android or PRoot acceptance. Run only after Gradle exits.
Usage: python3 tools/validation/mimo-parallel-smoke.py /absolute/mimo-or-wrapper
"""
import base64
import json
import os
import pathlib
import pty
import re
import secrets
import select
import signal
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request

binary=str(pathlib.Path(sys.argv[1]).resolve())
version=subprocess.check_output([binary,'--version'],text=True).strip()
with tempfile.TemporaryDirectory(prefix='kage-parallel-mimo-') as scratch:
    root=pathlib.Path(scratch)
    home=root/'shared-home'
    servers=[]
    try:
        for index in range(2):
            directory=root/f'task-{index+1}';directory.mkdir()
            password=secrets.token_urlsafe(32)
            env={**os.environ,'MIMOCODE_HOME':str(home),'MIMOCODE_SERVER_PASSWORD':password,
                 'MIMOCODE_SERVER_USERNAME':'mimocode','TERM':'xterm-256color'}
            master,slave=pty.openpty()
            process=subprocess.Popen([binary,'serve','--hostname','127.0.0.1','--port','0'],cwd=directory,
                env=env,stdin=slave,stdout=slave,stderr=slave,start_new_session=True)
            os.close(slave)
            servers.append({'process':process,'master':master,'password':password,'log':b'','directory':str(directory)})
        deadline=time.monotonic()+90
        while not all('base' in server for server in servers):
            if time.monotonic()>deadline:raise TimeoutError('Two servers did not become ready')
            for server in servers:
                if server['process'].poll() is not None:raise RuntimeError('Server exited before readiness')
                if 'base' in server:continue
                if select.select([server['master']],[],[],.1)[0]:
                    server['log']+=os.read(server['master'],8192)
                    found=re.search(rb'http://127\.0\.0\.1:(\d+)',server['log'])
                    if found:server['base']='http://127.0.0.1:'+found.group(1).decode()
        def request(server,path,body=None,password=None):
            auth=base64.b64encode(('mimocode:'+(password or server['password'])).encode()).decode()
            req=urllib.request.Request(server['base']+path,
                headers={'Authorization':'Basic '+auth,'Content-Type':'application/json'},
                data=None if body is None else json.dumps(body).encode())
            return urllib.request.urlopen(req,timeout=30)
        sessions=[]
        for index,server in enumerate(servers):
            with request(server,'/global/health') as response:assert json.load(response)['healthy'] is True
            try:
                request(server,'/global/health',password=servers[1-index]['password'])
                raise AssertionError('Sibling server password was accepted')
            except urllib.error.HTTPError as error:assert error.code==401
            with request(server,'/session',{}) as response:session=json.load(response)
            assert session['directory']==server['directory'],session
            sessions.append(session['id'])
            with request(server,'/event') as stream:
                for _ in range(20):
                    line=stream.readline(2_097_153)
                    if line.startswith(b'data:'):
                        assert json.loads(line[5:])['type']=='server.connected'
                        break
                else:raise AssertionError('No event handshake')
        assert len(set(sessions))==2
        os.killpg(servers[0]['process'].pid,signal.SIGTERM)
        servers[0]['process'].wait(timeout=10)
        with request(servers[1],'/global/health') as response:assert json.load(response)['healthy'] is True
        print(json.dumps({'version':version,'servers':2,'sharedHome':True,'distinctWorkingDirectories':True,
            'distinctSessions':True,'siblingPasswordRejected':True,'eventHandshakeBoth':True,
            'oneServerStopLeavesOtherHealthy':True,'modelRequestMade':False,
            'androidDevice':False,'proot':False},indent=2))
    finally:
        for server in servers:
            process=server['process']
            if process.poll() is None:
                os.killpg(process.pid,signal.SIGTERM)
                try:process.wait(timeout=10)
                except subprocess.TimeoutExpired:os.killpg(process.pid,signal.SIGKILL);process.wait()
            os.close(server['master'])
