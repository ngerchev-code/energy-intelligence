import datetime as dt
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import weekly  # noqa: E402


def mk_days(start, n, avg):
    d0 = dt.date.fromisoformat(start)
    return [dict(day=(d0 + dt.timedelta(days=i)).isoformat(), avg=avg, min=avg - 50, max=avg + 50, spread=100, neg=1 if i == 0 else 0,
                 rev1=100.0, rev2=150.0) for i in range(n)]


class WeeklyTest(unittest.TestCase):
    now = dt.datetime(2026, 12, 29, 20, tzinfo=dt.timezone.utc)  # Tuesday

    def test_last_week(self):
        self.assertEqual(weekly.last_week(self.now), (dt.date(2026, 12, 21), dt.date(2026, 12, 27)))

    def test_build(self):
        bess = dict(days=mk_days("2026-12-14", 7, 100.0) + mk_days("2026-12-21", 7, 150.0))
        mix = dict(days=[dict(date=d["day"], gen={"Nuclear": 50.0, "Solar": 25.0, "Wind Onshore": 25.0, "Fossil Brown coal/Lignite": 0}) for d in bess["days"]])
        carbon = dict(eua=dict(points=[["2026-12-14", 80.0, 1], ["2026-12-22", 88.0, 1]]), spreads=dict(days=[]))
        com = dict(sections=dict(bgh=dict(segments=dict(DA=dict(days=[dict(day="2026-12-22", vwap=70.0), dict(day="2026-12-15", vwap=60.0)])))))
        out = weekly.build(None, self.now, bess, mix, carbon, com)
        b = out["bulletins"][0]
        self.assertEqual(b["week"], "2026-W52")
        c = b["current"]
        self.assertEqual(c["price"]["avg"], 150.0)
        self.assertEqual(c["price"]["neg"], 1)
        self.assertEqual(c["battery"]["rev1"], 700.0)
        self.assertEqual(c["generation"]["res_share"], 50.0)
        self.assertEqual(c["co2"]["last"], 88.0)
        self.assertEqual(c["gas"]["avg"], 70.0)
        self.assertTrue(any("+50 %" in h for h in b["headlines"]))
        again = weekly.build(out, self.now, bess, mix, carbon, com)
        self.assertEqual(len(again["bulletins"]), 1)

    def test_no_data_keeps_prev(self):
        self.assertIsNone(weekly.build(None, self.now, None, None, None, None))


if __name__ == "__main__":
    unittest.main()
