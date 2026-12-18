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
