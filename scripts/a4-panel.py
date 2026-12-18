#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""A4 panel A/B. Fixed diagnostic only. No files staged on TV, no setting edits outside the trial."""
import argparse
import hashlib
import json
import pathlib
import queue
import shlex
import threading
import subprocess
import time
import uuid

PACKAGE = 'com.cbkii.redmoontv'
MAIN = 'com.jmstudios.redmoon.tv.A4PanelTrial'


def require(condition, detail):
    if not condition:
        raise RuntimeError(detail)


def shell(command):
    # Keep any paired automation credentials out of local argv and logs.
    reply = subprocess.run(['ssh', '-T', 'a4', 'sh'], input=(command + '\n').encode(),
                           capture_output=True, timeout=15)
    require(reply.returncode == 0, 'A4 shell failed')
    return reply.stdout.decode().strip()


def provider(method=None, body=None):
    uri = 'content://' + PACKAGE + '.diagnostics'
    args = ['content', 'call' if method else 'query', '--uri', uri if method else uri + '/automation']
    if method:
        args += ['--method', method]
    if body:
        args += ['--arg', json.dumps(body, separators=(',', ':'))]
    out = shell(shlex.join(args))
    return json.JSONDecoder().raw_decode(out[out.index('{"'):])[0]


def request(command, **data):
    pairing = provider('automation_pairing')
    require(pairing['enabled'], 'Paired automation is not enabled')
    key = str(uuid.uuid4())
    provider('automation', dict(data, token=pairing['token'], api_version=1, request_id=key, command=command))
    for _ in range(8):
        time.sleep(.3)
        state = provider()
        if any(r['request_id'] == key and r['state'] == 'applied' for r in state['results']):
            return key
    raise RuntimeError('No confirmation. Check temporary warmth state before continuing.')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=pathlib.Path, help='trusted local copy of the installed APK containing A4PanelTrial')
    parser.add_argument('--package', choices=[PACKAGE, PACKAGE + '.debug'], default=PACKAGE)
    parser.add_argument('--execute', action='store_true', help='temporarily snooze warmth and test blue gain')
    args = parser.parse_args()
    digest = hashlib.sha256(args.apk.read_bytes()).hexdigest()
    path = shell('pm path ' + args.package)
    require(path.startswith('package:/data/app/') and path.endswith('/base.apk') and '\n' not in path, 'Single APK required')
    apk = shlex.quote(path[8:])
    require(shell('sha256sum ' + apk).split()[0] == digest, 'Installed APK differs from trusted local APK')
    state = provider()
    rt = state['runtime']
    require(state['warmth'] is None and rt['screen_on'] and rt['overlay_attached'] and
            rt['overlay_strength'] > 0 and state['warmth_enabled'], 'Need active scheduled warmth with no overrides')
    require(rt['next_boundary_at'] - int(shell('date +%s')) * 1000 > 180000, 'Too close to a boundary')
    print('Baseline', digest, 'strength', rt['overlay_strength'], 'native', state['native_level'], flush=True)
    if not args.execute:
        return
    # Use only the package path checked above. No caller-provided path is passed as code.
    cmd = ('CLASSPATH=' + apk + ' exec app_process32 /system/bin ' + MAIN + ' trial')
    worker = subprocess.Popen(['ssh', '-T', 'a4', cmd], stdin=subprocess.PIPE,
                              stdout=subprocess.PIPE, text=True)
    messages = queue.Queue()

    def receive():
        for line in worker.stdout:
            messages.put(line.strip())
        messages.put('')

    def read():
        try:
            return messages.get(timeout=25)
        except queue.Empty:
            raise RuntimeError('No response from panel trial, inspect TV Settings')

    threading.Thread(target=receive, daemon=True).start()
    owner = None
    try:
        ready = read()
        print(ready, flush=True)
        require(ready.endswith('ready context=true blue=0'), 'Unsupported picture bank or gain')
        check = provider()
        require(check['warmth'] is None and check['runtime']['overlay_strength'] == rt['overlay_strength']
                and check['runtime']['pid'] == rt['pid'] and check['runtime']['screen_on'],
                'Warmth changed during setup')
        owner = request('snooze', scope='warmth', duration_seconds=90)
        print('Neutral baseline. Watch the movie, white text and black bars.', flush=True)
        time.sleep(3)
        layers = shell('dumpsys SurfaceFlinger --list')
        now = provider()
        pending = now.get('warmth') or {}
        require(pending.get('request_id') == owner and pending.get('value') == 0 and
                pending['expires'] - 1000 * int(shell('date +%s')) > 30000 and
                now['runtime']['screen_on'] and not now['runtime']['overlay_attached'] and
                'SurfaceView' in layers and PACKAGE not in layers, 'Need a playing SurfaceView and no Red Moon window')
        worker.stdin.write('Y')
        worker.stdin.flush()
        print(read(), flush=True)
        restored = read()
        print(restored, flush=True)
        require(restored.endswith('restored blue=0'), 'Check TV two-point blue gain manually before resuming')
        time.sleep(3)
    finally:
        try:
            worker.stdin.close()
        except BrokenPipeError:
            pass
        try:
            worker.wait(timeout=20)
        except subprocess.TimeoutExpired:
            # Only close the local SSH client. A remote restore may still be in flight.
            worker.terminate()
            worker.wait(timeout=5)
        if owner:
            current = provider()['warmth']
            if current and current.get('request_id') == owner:
                # Restore the visible value without waiting through an 888-second fade.
                new_id = request('warmth_set', value=rt['overlay_strength'], fade_seconds=0,
                                 expiry='duration', duration_seconds=15)
                current = provider()['warmth']
                if current and current.get('request_id') == new_id:
                    request('resume_auto', scope='warmth')
            final = provider()
            print('Returned to schedule', final['warmth'] is None,
                  'strength', final['runtime']['overlay_strength'], 'native', final['native_level'])


if __name__ == '__main__':
    main()
