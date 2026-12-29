import datetime as dt
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import units30  # noqa: E402

UTC = dt.timezone.utc


class Units30Test(unittest.TestCase):
    def test_aggregate(self):
        t0 = dt.datetime(2026, 12, 27, 22, tzinfo=UTC)
        mw = [0, 0, 200, 200, 0, 300]
        s = [dict(unit_id="U1", unit_name="KZL G9", psr="B14", resolution="PT60M",
                  points=[(t0 + dt.timedelta(hours=i), v) for i, v in enumerate(mw)])]
        prices = [(t0 + dt.timedelta(hours=i), 100.0 + i) for i in range(6)]
        a = units30.aggregate(s, prices)["U1"]
        self.assertEqual(a["mwh"], 700.0)
        self.assertEqual(a["max_mw"], 300.0)
        self.assertEqual(a["on_h"], 3.0)
        self.assertEqual(a["starts"], 2)
        self.assertEqual(a["rev"], round(200 * 102 + 200 * 103 + 300 * 105))
        self.assertTrue(a["last_on"])
        self.assertEqual(units30.aggregate(s, prices, prev_on={"U1": False})["U1"]["starts"], 2)
        self.assertIsNone(units30.aggregate(s, [])["U1"]["rev"])

    def test_build_incremental(self):
        now = dt.datetime(2026, 12, 29, 12, tzinfo=UTC)
        calls = []

        def fu(a, b):
            calls.append(a)
            return [dict(unit_id="U1", unit_name="AES", psr="B14", resolution="PT60M", points=[(a, 1000.0)])]

        out = units30.build(None, now, fu, lambda a, b: [(a, 50.0)], lambda p: "Nuclear", {"U1": 1040.0},
                            log=lambda *x: None, max_per_run=3)
        self.assertEqual(len(calls), 3)
        self.assertEqual(out["days"], ["2026-12-26", "2026-12-27", "2026-12-28"])
        u = out["units"][0]
        self.assertEqual(u["installed"], 1040.0)
        self.assertEqual(u["days"][0][1], 1000.0)
        self.assertEqual(u["days"][0][5], 50000)
        calls.clear()
        out2 = units30.build(out, now, fu, lambda a, b: [], lambda p: "Nuclear", None, log=lambda *x: None, max_per_run=3)
        self.assertEqual(len(calls), 3)  # three older days added
        self.assertEqual(len(out2["days"]), 6)
        self.assertEqual(out2["units"][0]["installed"], 1040.0)

    def test_wanted(self):
        d = units30.wanted_days(dt.datetime(2026, 12, 29, 12, tzinfo=UTC))
        self.assertEqual((len(d), d[0], d[-1]), (30, "2026-11-29", "2026-12-28"))


if __name__ == "__main__":
    unittest.main()
