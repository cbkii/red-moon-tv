# SPDX-License-Identifier: GPL-3.0-or-later
import hashlib
import importlib.util
import io
from pathlib import Path
import sys
import unittest
from unittest.mock import patch, Mock

spec = importlib.util.spec_from_file_location('panel', Path(__file__).resolve().parents[1] / 'a4-panel.py')
panel = importlib.util.module_from_spec(spec)
spec.loader.exec_module(panel)


class PanelRunnerTest(unittest.TestCase):
    def simulate(self, layers, *, changed=False, owner='trial'):
        base = dict(warmth=None, warmth_enabled=True, native_level=70,
                    runtime=dict(pid=42, screen_on=True, overlay_attached=True, overlay_strength=2,
                                 next_boundary_at=999999))
        paused = dict(base, warmth=dict(request_id='trial', value=0, expires=90000),
                      runtime=dict(base['runtime'], overlay_attached=False))
        check = dict(base, warmth={'request_id': 'other'}) if changed else base
        self.sink = io.StringIO()
        self.sent = []
        # Capture this iteration's sink. GC of an earlier mock must never
        # append its close event to the next scenario.
        def close(sink=self.sink, sent=self.sent):
            if not sink.closed:
                sent.append(sink.getvalue())
                io.StringIO.close(sink)
        self.sink.close = close
        worker = Mock(stdin=self.sink, stdout=io.StringIO(
            '1 ready context=true blue=0\n2 confirmed blue=-20\n3 restored blue=0\n'))
        fixture = Path(__file__)
        digest = hashlib.sha256(fixture.read_bytes()).hexdigest()
        self.actions = Mock(side_effect=['trial', 'temp', 'resume'])
        with patch.object(sys, 'argv', ['panel', str(fixture), '--execute']), \
             patch.object(panel, 'shell', side_effect=['package:/data/app/p/base.apk', digest, '0', layers, '0']), \
             patch.object(panel, 'request', self.actions), \
             patch.object(panel, 'provider', side_effect=[base, check, paused,
                 dict(warmth=dict(request_id=owner)), dict(base, warmth=dict(request_id='temp')), base]), \
             patch.object(panel.subprocess, 'Popen', return_value=worker), \
             patch.object(panel.time, 'sleep'), patch('builtins.print'):
            panel.main()

    def test_restores_initial_strength_then_schedule(self):
        self.simulate('SurfaceView - video')
        self.assertEqual(['Y'], self.sent)
        self.assertEqual(['snooze', 'warmth_set', 'resume_auto'], [c.args[0] for c in self.actions.call_args_list])
        self.assertEqual(2, self.actions.call_args_list[1].kwargs['value'])

    def test_does_not_override_a_newer_user_request(self):
        with self.assertRaises(RuntimeError):
            self.simulate('SurfaceView - video', changed=True)
        self.assertEqual([''], self.sent)
        self.actions.assert_not_called()

    def test_no_go_ahead_when_layer_unknown_or_other_overlay_present(self):
        for layers in ('', 'SurfaceView - video\n123 com.cbkii.redmoontv.debug#0'):
            with self.assertRaises(RuntimeError):
                self.simulate(layers, owner='newer')
            self.assertEqual([''], self.sent)
            self.actions.assert_called_once_with('snooze', scope='warmth', duration_seconds=90)
