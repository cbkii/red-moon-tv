# SPDX-License-Identifier: GPL-3.0-or-later
import importlib.util
import json
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location('watch', Path(__file__).resolve().parents[1] / 'a4-flicker.py')
watch = importlib.util.module_from_spec(spec)
spec.loader.exec_module(watch)


class CaptureTest(unittest.TestCase):
    def test_event_filter_distinguishes_variants_and_strips_details(self):
        lines = """
         1797555635.854  2753  2980 I am_proc_start: [0,1,2,com.cbkii.redmoontv.debug,activity,private]
         1797555635.855  2753  2980 I am_proc_died: [0,1,com.cbkii.redmoontv,200,3]
         1797555635.860  2753  2980 I am_schedule_service_restart: [0,com.cbkii.redmoontv/Service,1000]
         1797555635.876  2753  2980 I am_low_memory: 25
"""
        observed = list(watch.events(lines, watch.PACKAGES[0]))
        self.assertEqual([x['event'] for x in observed],
                         ['am_proc_died', 'am_schedule_service_restart', 'am_low_memory'])
        debug = list(watch.events(lines, watch.PACKAGES[-1]))
        self.assertEqual([x['event'] for x in debug], ['am_proc_start', 'am_low_memory'])
        self.assertNotIn('private', str(debug))

    def test_missing_is_not_zero_or_attached(self):
        self.assertEqual({'missing': True}, watch.snapshot('No services match', watch.PACKAGES[0]))

    def test_whitelist_and_package_check(self):
        dump = 'Client:\n    ' + json.dumps(dict(package=watch.PACKAGES[0], schema=5, metrics={'writes': 3},
            runtime={'overlay_attached': True, 'pid': 100, 'secret': 'private'}, arbitrary='private')) + '\n operation=idle'
        clean = watch.snapshot(dump, watch.PACKAGES[0])
        self.assertTrue(clean['overlay_attached'])
        self.assertEqual(clean['writes'], 3)
        self.assertNotIn('private', str(clean))
        with self.assertRaises(ValueError):
            watch.snapshot(dump, watch.PACKAGES[-1])

    def test_recovered_tint_alone_is_distinct_from_combined_dimming(self):
        def sample(alpha):
            return watch.snapshot(json.dumps(dict(
                package=watch.PACKAGES[0], schema=5,
                sample_context='root:private:boot:id=private:picture=6:input=7:private:hdr=0',
                runtime=dict(overlay_attached=True, overlay_strength=30,
                             filter_window=True, filter_alpha=alpha, gain_blue=0)
            )), watch.PACKAGES[0])
        partial, full = sample(57), sample(126)
        self.assertEqual(partial['overlay_strength'], full['overlay_strength'])
        self.assertNotEqual(partial['filter_alpha'], full['filter_alpha'])
        self.assertEqual((6, 0, 0), (full['picture'], full['raw_hdr'], full['gain_blue']))
        self.assertNotIn('private', json.dumps(full))

    def test_kernel_priority_may_differ_from_android(self):
        pkg = watch.PACKAGES[0]
        records = list(watch.events(
            f'123.000 1 2 I am_proc_died: [0,421,{pkg},200,3]\n'
            f'123.002 1 2 I am_schedule_service_restart: [0,{pkg}/Display,10851]', pkg))
        self.assertEqual((421, 200), (records[0]['pid'], records[0]['am_adj']))
        self.assertEqual(10851, records[1]['restart_delay_ms'])
        self.assertEqual(99, watch.kernel_score(lambda *_: '99\n', pkg, 421))

    def test_unreadable_score_is_unknown_and_missing_service_never_probed(self):
        for data in ('', 'permission denied', '99 200', '-1001', '1001'):
            self.assertIsNone(watch.kernel_score(lambda *_: data, watch.PACKAGES[0], 421))
        for pid in (None, 0, True, '421'):
            self.assertIsNone(watch.kernel_score(self.fail, watch.PACKAGES[0], pid))
        self.assertIsNone(watch.kernel_score(self.fail, 'other', 421))
