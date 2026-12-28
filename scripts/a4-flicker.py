#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Passive A4 continuity capture. Read the running service without starting its provider."""
import argparse
import datetime
import json
import re
import subprocess
import time

PACKAGES = ['com.cbkii.redmoontv' + s for s in ('', '.testing', '.debug')]
TAGS = ('am_proc_died', 'am_proc_start', 'am_kill', 'am_crash', 'am_anr',
        'am_schedule_service_restart', 'am_low_memory')
SERVICE = '/com.jmstudios.redmoon.tv.TvDisplayService'


def snapshot(text, package):
    # Service dumps are pretty-printed JSON followed by a non-JSON status line.
    start = text.find('{')
    if start < 0:
        return {'missing': True}
    report = json.JSONDecoder().raw_decode(text[start:])[0]
    if report.get('package') != package or report.get('schema') != 5:
        raise ValueError('unexpected diagnostic schema or package')
    runtime = report['runtime']
    keys = ('pid', 'reason', 'screen_on', 'operation', 'health_elapsed', 'next_health_elapsed',
            'next_boundary_at', 'overlay_attached', 'overlay_strength', 'warmth_state',
            'brightness_state', 'generation', 'pending', 'native_claimed',
            'filter_window', 'filter_alpha', 'gain_selected', 'gain_busy', 'gain_blocked', 'gain_blue')
    sample = {k: runtime.get(k) for k in keys}
    sample.update({k: report.get(k) for k in ('source_sha', 'report_at', 'native_level',
                   'sample_current_process', 'sample_age_ms', 'recovery_pending')})
    sample['phase'] = report.get('schedule', {}).get('phase')
    # Do not export the device fingerprint, boot identifier or input label.
    context = report.get('sample_context')
    if isinstance(context, str):
        match = re.search(r':picture=(\d+):input=.+:hdr=(-?\d+)$', context)
        if match:
            sample.update(picture=int(match[1]), raw_hdr=int(match[2]))
    for key in ('writes', 'calls', 'errors'):
        sample[key] = report.get('metrics', {}).get(key)
    return sample


def events(text, package):
    """Keep only lifecycle records for this package, and global low-memory markers."""
    for line in text.splitlines():
        m = re.match(r'^\s*(\d+\.\d+)\s+\d+\s+\d+\s+[A-Z]\s+(\w+)\s*:\s*(.*)', line)
        if not m or m[2] not in TAGS:
            continue
        if m[2] != 'am_low_memory' and not re.search(r'[\[,]' + re.escape(package) + r'[,/\]]', m[3]):
            continue
        # Do not export process arguments, crash details or unrelated app names.
        event = {'at': float(m[1]), 'event': m[2]}
        fields = m[3].strip('[]').split(',')
        if (m[2] == 'am_proc_died' and len(fields) == 5 and fields[2] == package
                and re.fullmatch(r'[0-9]{1,9}', fields[1]) and re.fullmatch(r'-?[0-9]{1,4}', fields[3])):
            event.update(pid=int(fields[1]), am_adj=int(fields[3]))
        if (m[2] == 'am_schedule_service_restart' and len(fields) == 3
                and fields[1].startswith(package + '/') and re.fullmatch(r'[0-9]{1,12}', fields[2])):
            event['restart_delay_ms'] = int(fields[2])
        yield event


def kernel_score(adb, package, pid):
    """Read only a live main process. The system's cached adjustment can differ."""
    if package not in PACKAGES or type(pid) is not int or pid <= 0:
        return None
    try:
        # A death between the service sample and either PID check leaves a gap.
        value = adb(f'test "$(pidof {package})" = {pid} && '
                    f'read -r score </proc/{pid}/oom_score_adj && '
                    f'test "$(pidof {package})" = {pid} && echo "$score"').strip()
    except (OSError, subprocess.SubprocessError):
        return None
    if re.fullmatch(r'-?[0-9]{1,4}', value) and -1000 <= int(value) <= 1000:
        return int(value)
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('-s', '--serial', required=True)
    parser.add_argument('--package', choices=PACKAGES, default=PACKAGES[0])
    parser.add_argument('--seconds', type=int, default=660)
    parser.add_argument('--interval', type=int, default=20)
    parser.add_argument('--memory', action='store_true', help='Also sample the live kernel process adjustment')
    args = parser.parse_args()
    if not (0 <= args.seconds <= 86400 and 10 <= args.interval <= 300):
        parser.error('Use 0..86400 seconds, 10..300 between samples')

    def adb(*command):
        return subprocess.check_output(['adb', '-s', args.serial, 'shell', *command],
                                       timeout=12, text=True, errors='replace')

    def emit(value):
        print(json.dumps(value, separators=(',', ':')), flush=True)

    start = time.monotonic()
    previous = 0
    while True:
        stamp = datetime.datetime.now(datetime.timezone.utc).isoformat()
        try:
            sample = snapshot(adb('dumpsys', 'activity', 'service', args.package + SERVICE), args.package)
            if args.memory:
                sample['oom_score_adj'] = kernel_score(adb, args.package, sample.get('pid'))
            emit(dict(sample, host_utc=stamp))
            # Read a bounded tail. Lost transport or a wrapped log is a gap, never a pass.
            lines = adb('logcat', '-b', 'events', '-d', '-t', '500', '-v', 'epoch', '-s', *[tag + ':I' for tag in TAGS])
            latest = previous
            for event in events(lines, args.package):
                if event['at'] > previous:
                    emit(event)
                latest = max(latest, event['at'])
            previous = latest
        except (OSError, subprocess.SubprocessError, ValueError, KeyError, TypeError) as error:
            emit({'host_utc': stamp, 'gap': type(error).__name__})
        remaining = args.seconds - (time.monotonic() - start)
        if remaining <= 0:
            break
        time.sleep(min(args.interval, remaining))


if __name__ == '__main__':
    main()
