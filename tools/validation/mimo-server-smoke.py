#!/usr/bin/env python3
"""Smoke an unmodified official host MiMo executable, without a model key or paid request.

Usage: python3 tools/validation/mimo-server-smoke.py /path/to/mimo
This is a host API/PTY check, not an Android/ARM64 or model-turn validation.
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

binary = str(pathlib.Path(sys.argv[1]).resolve())
version = subprocess.check_output([binary, '--version'], text=True).strip()
with tempfile.TemporaryDirectory(prefix='kage-mimo-smoke-') as home:
    password = secrets.token_urlsafe(32)
    env = {**os.environ, 'MIMOCODE_HOME': home, 'MIMOCODE_SERVER_PASSWORD': password,
           'MIMOCODE_SERVER_USERNAME': 'mimocode', 'TERM': 'xterm-256color'}
    master, slave = pty.openpty()
    process = subprocess.Popen([binary, 'serve', '--hostname', '127.0.0.1', '--port', '0'],
                               cwd=home, env=env, stdin=slave, stdout=slave, stderr=slave,
                               start_new_session=True)
    os.close(slave)
    try:
        log = b''
        deadline = time.monotonic() + 60
        while time.monotonic() < deadline:
            if process.poll() is not None:
                raise RuntimeError('MiMo exited before advertising a listener')
            if select.select([master], [], [], 1)[0]:
                log += os.read(master, 8192)
                match = re.search(rb'http://127\.0\.0\.1:(\d+)', log)
                if match:
                    break
        else:
            raise TimeoutError('MiMo server did not advertise loopback listener')
        base = 'http://127.0.0.1:' + match.group(1).decode()
        authorization = 'Basic ' + base64.b64encode(('mimocode:' + password).encode()).decode()
        def request(path, data=None, auth=True):
            headers = {'Authorization': authorization} if auth else {}
            if data is not None:
                headers['Content-Type'] = 'application/json'
            req = urllib.request.Request(base + path, headers=headers,
                                         data=None if data is None else json.dumps(data).encode())
            return urllib.request.urlopen(req, timeout=30)
        try:
            request('/global/health', auth=False)
            raise AssertionError('Unauthenticated health unexpectedly accepted')
        except urllib.error.HTTPError as error:
            assert error.code == 401, error.code
        with request('/global/health') as response:
            health = json.load(response)
            assert health['healthy'] is True
        with request('/event') as stream:
            assert stream.headers['Content-Type'].startswith('text/event-stream')
            event = None
            for _ in range(20):
                line = stream.readline(2_097_153)
                assert len(line) <= 2_097_152
                if line.startswith(b'data:'):
                    event = json.loads(line[5:])
                    break
            assert event is not None and event['type'] == 'server.connected', event
        with request('/session', {}) as response:
            session = json.load(response)
            assert session['id'].startswith('ses_'), session
        with request('/provider') as response:
            providers = json.load(response)
            assert isinstance(providers['all'], list) and isinstance(providers['connected'], list)
        print(json.dumps({'version': version, 'serverVersion': health['version'],
                          'pty': True, 'unauthenticatedStatus': 401, 'health': True,
                          'eventStream': True, 'createSession': True, 'providerDiscovery': True,
                          'modelRequestMade': False, 'platform': 'host-linux-x64'}, indent=2))
    finally:
        os.killpg(process.pid, signal.SIGTERM)
        try:
            process.wait(timeout=10)
        except subprocess.TimeoutExpired:
            os.killpg(process.pid, signal.SIGKILL)
            process.wait()
        os.close(master)
