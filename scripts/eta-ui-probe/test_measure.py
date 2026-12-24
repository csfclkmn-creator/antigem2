"""Synthetic gfxinfo and CHAT_PERF cases. No device connection."""

import unittest
from unittest.mock import patch

import measure


class MeasurementTest(unittest.TestCase):
    def test_interval_uses_only_new_samples(self):
        old = measure.histogram("1ms=400 8ms=10 16ms=0 32ms=0")
        new = measure.histogram("1ms=400 8ms=20 16ms=9 32ms=1")
        self.assertEqual(measure.interval(old, new), {"samples": 20, "median_ms": 8, "p95_ms": 16})
        self.assertIsNone(measure.interval(old, old))
        self.assertIsNone(measure.interval(new, old))
        self.assertIsNone(measure.interval(old, {8: 500}))
        self.assertIsNone(measure.interval({}, {}))

    @patch.object(measure, "shell")
    def test_only_numeric_fields_in_the_requested_window(self, shell):
        shell.return_value = """
99.9 D CHAT_PERF: [agent id] +23ms FIRST FRAME rows=999
100.1 D CHAT_PERF: [agent id] +10ms net https://invalid.example/rows=4
100.2 D CHAT_PERF: [agent id] +15ms rows built msgs=8 rows=30 parses=2 build=5ms
100.3 D CHAT_PERF: [agent id] +22ms FIRST FRAME rows=30 heap=80MB
100.4 D CHAT_PERF: stream 10s: emits=8 (0.8/s, avg convert=1.6ms) builds=4 (avg build=2,7ms) parses=1 heap=85MB
101.1 D CHAT_PERF: [agent id] +19ms FIRST FRAME rows=1000
"""
        self.assertEqual(list(measure.chat_metrics(100, 101)), [
            {"stage": "rows built", "elapsed_ms": 15, "msgs": 8, "rows": 30, "parses": 2, "build_ms": 5},
            {"stage": "FIRST FRAME", "elapsed_ms": 22, "rows": 30, "heap_mib": 80},
            {"stage": "stream", "emits": 8, "convert_ms": 1.6, "builds": 4, "build_ms": 2.7,
             "parses": 1, "heap_mib": 85},
        ])


if __name__ == "__main__":
    unittest.main()
