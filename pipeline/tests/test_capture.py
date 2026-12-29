import datetime as dt
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import capture  # noqa: E402

UTC = dt.timezone.utc


class CaptureTest(unittest.TestCase):
    def test_monthly(self):
        t0 = dt.datetime(2026, 6, 10, 0, tzinfo=UTC)  # 03:00 Sofia
        prices = [(t0 + dt.timedelta(hours=i), p) for i, p in enumerate([100, 100, -10, 0, 200, 100])]
        solar = [(t0 + dt.timedelta(hours=2), 10.0), (t0 + dt.timedelta(hours=3), 10.0), (t0 + dt.timedelta(hours=4), 0.0)]
        wind = [(t0 + dt.timedelta(hours=i), 5.0) for i in range(6)]
        r = capture.monthly({"solar": solar, "wind": wind}, prices)[0]
        self.assertEqual(r["month"], "2026-06")
        self.assertAlmostEqual(r["base"], 490 / 6, places=2)
        self.assertEqual(r["solar"]["mwh"], 20)
        self.assertAlmostEqual(r["solar"]["capture"], -5.0)
        self.assertEqual(r["solar"]["neg_share"], 100.0)
        self.assertAlmostEqual(r["wind"]["capture"], 490 / 6, places=2)
        self.assertEqual(r["neg_hours"], 1.0)

    def test_build_once_a_day(self):
        now = dt.datetime(2026, 12, 29, 12, tzinfo=UTC)
        prev = dict(retrieved_at="2026-12-29T03:00Z", months=[1])
        self.assertIs(capture.build(prev, now, None, None), prev)
        t = dt.datetime(2026, 6, 1, tzinfo=UTC)
        out = capture.build(None, now, lambda c, a, b: [(t, 10.0)], lambda a, b: [(t, 50.0)], log=lambda *x: None)
        self.assertEqual(out["months"][0]["solar"]["capture"], 50.0)


if __name__ == "__main__":
    unittest.main()
