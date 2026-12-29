import datetime as dt
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import infra  # noqa: E402

NOW = dt.datetime(2026, 12, 29, 12, tzinfo=dt.timezone.utc)
PLANTS = [
    {"type": "way", "id": 1, "center": {"lat": 42.1, "lon": 25.1}, "tags": {"power": "plant", "plant:source": "solar", "plant:output:electricity": "60.4 MW", "name": "ФЕЦ Х"}},
    {"type": "node", "id": 2, "lat": 43.5, "lon": 28.5, "tags": {"power": "generator", "generator:source": "wind", "generator:output:electricity": "3000 kW"}},
    {"type": "way", "id": 3, "center": {"lat": 43.2, "lon": 27.7}, "tags": {"power": "plant", "plant:source": "coal;gas", "plant:output:electricity": "yes"}},
]
GAS = [
    {"type": "way", "id": 9, "tags": {"man_made": "pipeline", "substance": "gas", "operator": "Булгартрансгаз ЕАД"},
     "geometry": [{"lat": 42.0, "lon": 25.0}, {"lat": 42.0001, "lon": 25.0001}, {"lat": 42.1, "lon": 25.2}]},
    {"type": "node", "id": 10, "lat": 43.33, "lon": 23.58, "tags": {"place": "village", "name": "Чирен"}},
    {"type": "way", "id": 11, "bounds": {"minlat": 42.53, "maxlat": 42.55, "minlon": 27.32, "maxlon": 27.34}, "tags": {"industrial": "refinery", "name": "ЛУКОЙЛ Нефтохим Бургас"}},
]


class InfraTest(unittest.TestCase):
    def test_units(self):
        self.assertEqual(infra.mw("60.4 MW"), 60.4)
        self.assertEqual(infra.mw("3000 kW"), 3.0)
        self.assertEqual(infra.mw("1.2 GW"), 1200.0)
        self.assertIsNone(infra.mw("yes"))
        self.assertIsNone(infra.mw(None))

    def test_build(self):
        out = infra.build(None, NOW, fetch=lambda q: PLANTS if "power" in q else GAS)
        p = {x["id"]: x for x in out["plants"]}
        self.assertEqual(p["w1"]["k"], "solar")
        self.assertEqual(p["w1"]["mw"], 60.4)
        self.assertEqual(p["n2"]["t"], 1)  # single turbine
        self.assertEqual(p["w3"]["k"], "coal")
        self.assertIsNone(p["w3"]["mw"])  # 'yes' is not a capacity
        self.assertEqual(len(out["pipelines"][0]["c"]), 2)  # near-duplicate point dropped
        keys = {f.get("key") for f in out["facilities"]}
        self.assertIn("chiren", keys)
        self.assertIn("neftochim", keys)
        self.assertIn("ODbL", out["license"])

    def test_ttl_and_failure_keep_previous(self):
        prev = {"retrieved_at": "2026-12-29T06:00:00Z", "plants": [1]}
        self.assertIs(infra.build(prev, NOW, fetch=lambda q: 1 / 0), prev)  # within TTL
        old = {"retrieved_at": "2026-12-27T06:00:00Z", "plants": [1]}

        def boom(q):
            raise RuntimeError("down")
        self.assertIs(infra.build(old, NOW, fetch=boom, log=lambda *a: None), old)


if __name__ == "__main__":
    unittest.main()
