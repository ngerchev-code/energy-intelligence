import datetime as dt
import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import strategy as S

NOW = dt.datetime(2026, 12, 2, 21, 0, tzinfo=dt.timezone.utc)


class Radar(unittest.TestCase):
    # Headlines below are real titles from the Balkan Green Energy News Bulgaria feed (Oct-Nov 2026).
    def test_tender_with_money(self):
        c = S.classify_project("Bulgaria launches EUR 350 million tender for second dam at Chaira pumped storage plant", "")
        self.assertEqual(c["country"], "България")
        self.assertIn("ПАВЕЦ", c["tech"])
        self.assertEqual(c["stage"], "Търг / програма")
        self.assertEqual((c["money_m"], c["currency"]), (350.0, "EUR"))

    def test_factory_capacity(self):
        c = S.classify_project("VESS Modules opens 1 GW solar panel factory in Bulgaria", "")
        self.assertEqual(c["mw"], 1000.0)
        self.assertIn("PV", c["tech"])
        self.assertIn("Производство", c["tech"])
        self.assertEqual(c["stage"], "Въведен в експлоатация")
        c = S.classify_project("Solarpro installs 602 MWh battery system in Bulgaria, setting new regional record", "")
        self.assertEqual((c["mwh"], c["stage"]), (602.0, "Въведен в експлоатация"))

    def test_policy_story(self):
        c = S.classify_project("Bulgaria plans 5% tax on standalone battery revenues, raising investor concerns", "")
        self.assertEqual(c["kind"], "пазар и регулация")
        self.assertIn("BESS", c["tech"])

    def test_not_regional(self):
        self.assertIsNone(S.classify_project("Texas adds 2 GW of batteries", "ERCOT storage fleet grows"))

    def test_capacity_units(self):
        self.assertEqual(S.extract_capacity("a 124 MW / 496 MWh battery and 1.2 GWh more"), (124.0, 1200.0))
        self.assertEqual(S.extract_capacity("no numbers here"), (None, None))
        self.assertEqual(S.extract_capacity("1,500 MW of solar"), (1500.0, None))
        # Real pv magazine summary: yearly generation is not storage capacity; GWp counts as power.
        self.assertEqual(S.extract_capacity("Romania's 1.36 GWp Dama Solar development, which is expected to "
                                            "generate around 1,800 GWh of electricity annually"), (1360.0, None))

    def test_money(self):
        self.assertEqual(S.extract_money("a EUR 1.2 billion loan"), (1200.0, "EUR"))
        self.assertEqual(S.extract_money("worth 45 million euros"), (45.0, "EUR"))
        self.assertEqual(S.extract_money("nothing"), (None, None))

    def test_word_boundaries(self):
        # "fid" must not match inside "confidence"; "plans" not inside "explanations".
        c = S.classify_project("Bulgaria battery market confidence grows", "Explanations of solar trends")
        self.assertNotEqual(c["stage"], "Финансиране / FID")

    def test_merge_and_dedupe(self):
        raw = [{"title": "Bulgaria commissions 50 MW battery", "summary": "", "link": "https://x/1",
                "source": "S", "published": "2026-11-30T10:00Z"},
               {"title": "Bulgaria commissions 50 MW battery!", "summary": "", "link": "https://y/1",
                "source": "T", "published": "2026-11-30T11:00Z"},
               {"title": "Old Bulgaria solar park", "summary": "", "link": "https://x/2",
                "source": "S", "published": "2025-01-01T10:00Z"}]
        items = S.radar_items(raw, [], NOW)
        self.assertEqual(len(items), 1)
        self.assertEqual(items[0]["stage"], "Въведен в експлоатация")
        summ = S.radar_summary(items, NOW)
        self.assertEqual(summ["items_bg"], 1)
        self.assertEqual(summ["bg_by_tech"]["BESS"]["mw"], 50.0)


class Forums(unittest.TestCase):
    def test_phases_and_order(self):
        evs = [{"id": "a", "url": "u", "start": "2027-02-22", "end": "2027-02-24", "topics": ["BESS"], "country": "Великобритания"},
               {"id": "b", "url": "u", "start": None, "end": None, "topics": [], "country": "България"},
               {"id": "c", "url": "u", "start": "2026-10-01", "end": "2026-10-02", "topics": [], "country": "България"},
               {"id": "d", "url": "u", "start": "2026-12-01", "end": "2026-12-03", "topics": [], "country": "България"}]
        out = S.forums(evs, None, NOW, check=lambda u: True)["events"]
        self.assertEqual([e["id"] for e in out], ["d", "a", "b", "c"])
        self.assertEqual(out[0]["phase"], "тече")
        self.assertEqual(out[1]["days_left"], 82)  # 02.12.2026 -> 22.02.2027
        self.assertTrue(out[1]["link"]["ok"])

    def test_link_checked_once_a_day(self):
        calls = []
        prev = {"events": [{"id": "a", "link": {"ok": True, "checked": "2026-12-02T08:00Z"}}]}
        S.forums([{"id": "a", "url": "u", "start": None, "topics": []}], prev, NOW, check=lambda u: calls.append(u))
        self.assertEqual(calls, [])

    def test_curated_file_is_valid(self):
        evs = S.load_forum_list()
        self.assertGreater(len(evs), 3)
        for e in evs:
            self.assertTrue(e["url"].startswith("https://"), e["id"])
            self.assertTrue(e["sources"], e["id"])
            self.assertIn(e["status"], ("confirmed", "date_conflict", "unannounced"))
            if e["status"] == "unannounced":
                self.assertIsNone(e["start"], e["id"])
            else:
                self.assertIsNotNone(S._date(e["start"]), e["id"])


class Lab(unittest.TestCase):
    def test_daily_spread(self):
        p = [10, 20, 30, 40, 50, 60]
        self.assertEqual(S.daily_spread(p, 1), 50)
        self.assertEqual(S.daily_spread(p, 2), 40)  # (55) - (15)
        self.assertIsNone(S.daily_spread([1, 2, 3], 2))

    def test_ordered_cycle_respects_order(self):
        # The cheapest hours come AFTER the expensive ones: no profitable cycle exists.
        self.assertEqual(S.ordered_cycle_value([100, 90, 10, 5], 1, 1.0), 0.0)
        # Charge at 10, discharge at 100, efficiency 0.9 -> 100*0.9 - 10 = 80.
        self.assertAlmostEqual(S.ordered_cycle_value([10, 50, 100, 20], 1, 0.9), 80.0)
        # Two-hour blocks: charge 0+10, discharge 90+100 -> 190*0.9 - 10 = 161.
        self.assertAlmostEqual(S.ordered_cycle_value([0, 10, 50, 90, 100], 2, 0.9), 161.0)

    def test_lab_on_synthetic_year(self):
        hours = []
        t = dt.datetime(2026, 1, 1, 22, tzinfo=dt.timezone.utc)  # 00:00 Sofia
        for d in range(40):
            for h in range(24):
                price = 50.0 if h < 12 else 150.0
                if h == 13 and d == 0:
                    price = -5.0
                hours.append([(t + dt.timedelta(hours=24 * d + h)).strftime("%Y-%m-%dT%HZ"), price])
        out = S.lab({"source": "test", "hours": hours}, NOW)
        self.assertEqual(out["period"]["days"], 40)
        self.assertEqual(out["spread"]["1h"]["p50"], 100.0)
        self.assertEqual(out["negative_hours_total"], 1)
        # 2h cycle: charge 2x50, discharge 2x150 at 0.88 -> 264 - 100 = 164 EUR/MW/day
        self.assertEqual(out["cycle_value"]["2h"]["median_day"], 164.0)

    def test_lab_needs_data(self):
        self.assertIsNone(S.lab(None, NOW))
        self.assertIsNone(S.lab({"hours": []}, NOW))


class Build(unittest.TestCase):
    def test_build_writes_files_without_network(self):
        class F:
            STATUS = {}
            @staticmethod
            def http_get(*a, **k):
                raise RuntimeError("offline")
            @staticmethod
            def parse_feed(b):
                return []
            @staticmethod
            def parse_date(s):
                return None
            @staticmethod
            def mark(*a, **k):
                pass
        news = [{"title": "Bulgaria commissions 50 MW battery", "summary_original": "", "link": "https://x",
                 "source": "S", "published": "2026-11-30T10:00Z"}]
        with tempfile.TemporaryDirectory() as d:
            rep = S.build(d, NOW, news, F, lambda name: None)
            self.assertEqual(rep["radar"], 1)
            self.assertIn("forums", rep)
            with open(os.path.join(d, "forums.json"), encoding="utf-8") as f:
                ev = json.load(f)["events"]
            self.assertTrue(all(e["link"]["ok"] is False for e in ev))  # offline -> not reachable, honestly


if __name__ == "__main__":
    unittest.main()
