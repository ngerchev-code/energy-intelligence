import datetime as dt
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import carbon  # noqa: E402

HERE = os.path.dirname(__file__)


class CarbonTest(unittest.TestCase):
    def test_parse_real_report(self):
        with open(os.path.join(HERE, "eex_eua_2026_sample.xlsx"), "rb") as f:
            a = carbon.parse_report(f.read())
        self.assertGreater(len(a), 100)
        last = max(a, key=lambda x: x["day"])
        self.assertEqual(last["day"], "2026-12-14")
        self.assertAlmostEqual(last["price"], 80.86)
        self.assertTrue(all(30 < x["price"] < 200 for x in a))

    def test_daily_vwap(self):
        d = carbon.daily([dict(day="2026-01-07", price=80, volume=1), dict(day="2026-01-07", price=90, volume=3),
                          dict(day="2026-01-06", price=70, volume=2)])
        self.assertEqual(d, [["2026-01-06", 70.0, 2], ["2026-01-07", 87.5, 4]])

    def test_spreads(self):
        eua = [["2026-12-10", 80.0, 1], ["2026-12-14", 81.0, 1]]
        rows = carbon.spreads([dict(day="2026-12-15", avg=150.0), dict(day="2026-12-30", avg=100.0)],
                              [dict(day="2026-12-15", vwap=40.0)], eua)
        self.assertEqual(len(rows), 1)  # EUA older than 7 days on 30.12 -> no row
        r = rows[0]
        self.assertAlmostEqual(r["co2_gas"], 81 * 0.202 / 0.5, places=2)
        self.assertAlmostEqual(r["css"], 150 - 80 - 81 * 0.202 / 0.5, places=2)
        self.assertAlmostEqual(r["lig_margin"], 150 - 81 * 1.1, places=2)

    def test_build_keeps_prev_on_failure(self):
        now = dt.datetime(2026, 12, 29, 12, tzinfo=dt.timezone.utc)
        def bad(u):
            raise OSError("down")
        self.assertIsNone(carbon.build(None, now, [], [], get=bad, log=lambda *a: None))
        prev = dict(eua=dict(points=[["2026-12-14", 81.0, 1]], refreshed_at="2026-12-29T00:00:00Z"), spreads=dict(days=[]))
        out = carbon.build(prev, now, [dict(day="2026-12-15", avg=120.0)], [], get=bad, log=lambda *a: None)
        self.assertEqual(out["spreads"]["days"][0]["lig_margin"], round(120 - 81 * 1.1, 2))


if __name__ == "__main__":
    unittest.main()
