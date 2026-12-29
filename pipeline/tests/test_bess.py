import datetime as dt
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import bess  # noqa: E402

UTC = dt.timezone.utc


def day_points(day: str, prices_by_hour, step=15):
    """Points for a full Sofia day (winter, UTC+2) with a price per local hour."""
    d = dt.date.fromisoformat(day)
    start = dt.datetime(d.year, d.month, d.day, tzinfo=bess.SOFIA).astimezone(UTC)
    out = []
    for i in range(24 * 60 // step):
        t = start + dt.timedelta(minutes=i * step)
        out.append([t.strftime("%Y-%m-%dT%H:%MZ"), prices_by_hour(i * step // 60)])
    return out


class OptimiseTest(unittest.TestCase):
    def test_flat_prices_earn_nothing(self):
        r, acts = bess.optimise([100.0] * 96, 15, 1)
        self.assertEqual(r, 0.0)
        self.assertTrue(all(a == 0 for a in acts))

    def test_one_cycle_hand_computed(self):
        # hourly: 2 cheap hours at 10, 2 dear hours at 200, rest 100. 1 MW/2 MWh, eta = sqrt(0.88)
        prices = [100.0] * 24
        prices[3] = prices[4] = 10.0
        prices[18] = prices[19] = 200.0
        r, acts = bess.optimise(prices, 60, 1)
        eta = 0.88 ** 0.5
        expected = 2 * 200 * eta - 2 * 10 / eta
        self.assertAlmostEqual(r, round(expected, 2), places=2)
        self.assertEqual(acts[3], 1)
        self.assertEqual(acts[18], -1)
        self.assertEqual(sum(1 for a in acts if a == -1), 2)  # one cycle of 2 MWh

    def test_ends_empty_and_respects_cycles(self):
        prices = [10.0, 200.0] * 12
        r1, a1 = bess.optimise(prices, 60, 1)
        r2, a2 = bess.optimise(prices, 60, 2)
        self.assertEqual(sum(a1), 0)  # charged levels == discharged levels: battery ends empty
        self.assertEqual(sum(1 for a in a1 if a == -1), 2)
        self.assertEqual(sum(1 for a in a2 if a == -1), 4)
        self.assertGreater(r2, r1)

    def test_negative_prices_are_paid_to_charge(self):
        prices = [-20.0] * 2 + [50.0] * 22
        r, _ = bess.optimise(prices, 60, 1)
        self.assertGreater(r, 2 * 50 * 0.88 ** 0.5)  # earns on the charge too


class BuildTest(unittest.TestCase):
    def test_complete_days_windows_summary(self):
        pts = day_points("2026-12-27", lambda h: 20.0 if h in (2, 3) else (250.0 if h in (18, 19) else 100.0))
        pts += day_points("2026-12-28", lambda h: 100.0)
        pts += day_points("2026-12-29", lambda h: 100.0)[:50]  # incomplete: ignored
        now = dt.datetime(2026, 12, 29, 8, tzinfo=UTC)
        out = bess.build(None, now, pts)
        self.assertEqual([r["day"] for r in out["days"]], ["2026-12-27", "2026-12-28"])
        d = out["days"][0]
        self.assertEqual(d["charge"], "02:00–04:00")
        self.assertEqual(d["discharge"], "18:00–20:00")
        self.assertEqual(d["spread"], 230.0)
        self.assertEqual(out["days"][1]["rev1"], 0.0)
        self.assertEqual(out["summary"]["month_days"], 2)
        self.assertEqual(out["kind"], "scenario")

    def test_prev_kept_and_newer_wins(self):
        prev = {"days": [{"day": "2026-12-01", "rev1": 5.0, "rev2": 6.0}]}
        now = dt.datetime(2026, 12, 29, 8, tzinfo=UTC)
        out = bess.build(prev, now, day_points("2026-12-28", lambda h: 100.0))
        self.assertEqual([r["day"] for r in out["days"]], ["2026-12-01", "2026-12-28"])
        self.assertIsNone(bess.build(None, now, None))

    def test_dst_day_has_92_quarters(self):
        d = dt.date(2027, 3, 28)  # spring forward in Sofia: 23 hours
        start = dt.datetime(2027, 3, 28, tzinfo=bess.SOFIA).astimezone(UTC)
        pts = [(start + dt.timedelta(minutes=15 * i), 50.0) for i in range(92)]
        ok, step = bess.complete(d.isoformat(), pts)
        self.assertTrue(ok)
        self.assertEqual(step, 15)


if __name__ == "__main__":
    unittest.main()
