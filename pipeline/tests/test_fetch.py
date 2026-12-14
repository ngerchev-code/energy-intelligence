import os, sys, unittest
sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import fetch
import tutorial
import mix30

A44 = b"""<?xml version="1.0" encoding="UTF-8"?>
<Publication_MarketDocument xmlns="urn:iec62325.351:tc57wg16:451-3:publicationdocument:7:3">
 <TimeSeries><curveType>A03</curveType>
  <Period><timeInterval><start>2026-11-16T23:00Z</start><end>2026-11-17T00:00Z</end></timeInterval>
   <resolution>PT15M</resolution>
   <Point><position>1</position><price.amount>90.5</price.amount></Point>
   <Point><position>3</position><price.amount>80</price.amount></Point>
  </Period></TimeSeries>
</Publication_MarketDocument>"""

A75 = b"""<GL_MarketDocument xmlns="urn:iec62325.351:tc57wg16:451-6:generationloaddocument:3:0">
 <TimeSeries><inBiddingZone_Domain.mRID codingScheme="A01">10YCA-BULGARIA-R</inBiddingZone_Domain.mRID>
  <curveType>A01</curveType><MktPSRType><psrType>B14</psrType></MktPSRType>
  <Period><timeInterval><start>2026-11-17T00:00Z</start><end>2026-11-17T02:00Z</end></timeInterval>
   <resolution>PT60M</resolution>
   <Point><position>1</position><quantity>2040</quantity></Point>
   <Point><position>2</position><quantity>2038</quantity></Point>
  </Period></TimeSeries></GL_MarketDocument>"""

A73 = b"""<GL_MarketDocument xmlns="urn:iec62325.351:tc57wg16:451-6:generationloaddocument:3:0">
 <TimeSeries><inBiddingZone_Domain.mRID codingScheme="A01">10YCA-BULGARIA-R</inBiddingZone_Domain.mRID>
  <curveType>A01</curveType><MktPSRType><psrType>B14</psrType>
   <PowerSystemResources><mRID codingScheme="A01">32W-UNIT-5</mRID><name>KOZLODUY U5</name></PowerSystemResources>
  </MktPSRType>
  <Period><timeInterval><start>2026-11-17T00:00Z</start><end>2026-11-17T02:00Z</end></timeInterval>
   <resolution>PT60M</resolution>
   <Point><position>1</position><quantity>1000</quantity></Point>
   <Point><position>2</position><quantity>990</quantity></Point>
  </Period></TimeSeries>
 <TimeSeries><inBiddingZone_Domain.mRID codingScheme="A01">10YCA-BULGARIA-R</inBiddingZone_Domain.mRID>
  <curveType>A01</curveType><MktPSRType><psrType>B02</psrType>
   <PowerSystemResources><mRID codingScheme="A01">32W-TPP-1</mRID><name>TPP BLOCK 1</name></PowerSystemResources>
  </MktPSRType>
  <Period><timeInterval><start>2026-11-17T00:00Z</start><end>2026-11-17T02:00Z</end></timeInterval>
   <resolution>PT60M</resolution>
   <Point><position>1</position><quantity>150</quantity></Point>
   <Point><position>2</position><quantity>140</quantity></Point>
  </Period></TimeSeries></GL_MarketDocument>"""

A71 = b"""<GL_MarketDocument xmlns="urn:iec62325.351:tc57wg16:451-6:generationloaddocument:3:0">
 <TimeSeries><inBiddingZone_Domain.mRID codingScheme="A01">10YCA-BULGARIA-R</inBiddingZone_Domain.mRID>
  <curveType>A01</curveType><MktPSRType><psrType>B14</psrType>
   <PowerSystemResources><mRID codingScheme="A01">32W-UNIT-5</mRID><name>KOZLODUY U5</name></PowerSystemResources>
  </MktPSRType>
  <Period><timeInterval><start>2025-12-31T22:00Z</start><end>2026-12-31T22:00Z</end></timeInterval>
   <resolution>P1Y</resolution>
   <Point><position>1</position><quantity>1040</quantity></Point>
  </Period></TimeSeries></GL_MarketDocument>"""

ACK = b"""<Acknowledgement_MarketDocument xmlns="urn:iec62325.351:tc57wg16:451-1:acknowledgementdocument:7:0">
 <Reason><code>999</code><text>No matching data found for Data item</text></Reason></Acknowledgement_MarketDocument>"""


class T(unittest.TestCase):
    def test_a03_fills_gaps(self):
        s = fetch.parse_entsoe(A44)
        self.assertEqual(len(s[0]["points"]), 4)       # 4 quarter-hours
        self.assertEqual(s[0]["points"][1][1], 90.5)   # position 2 repeats position 1
        self.assertEqual(s[0]["points"][3][1], 80.0)
        self.assertEqual(s[0]["resolution"], "PT15M")

    def test_generation_psr(self):
        s = fetch.parse_entsoe(A75)
        self.assertEqual(s[0]["psr"], "B14")
        self.assertEqual(s[0]["in"], "10YCA-BULGARIA-R")
        self.assertEqual(fetch.PSR[s[0]["psr"]], "Nuclear")
        self.assertEqual(s[0]["points"][1][0].hour, 1)

    def test_units_per_unit_with_installed(self):
        actual, installed = fetch.parse_entsoe(A73), fetch.parse_entsoe(A71)
        self.assertEqual(actual[0]["unit_id"], "32W-UNIT-5")
        self.assertEqual(actual[0]["unit_name"], "KOZLODUY U5")
        self.assertEqual(len(installed[0]["points"]), 1)
        u = fetch.build_units(actual, installed)
        self.assertEqual([x["name"] for x in u], ["KOZLODUY U5", "TPP BLOCK 1"])  # largest first
        self.assertEqual(u[0]["installed"], 1040.0)
        self.assertIsNone(u[1]["installed"])                                    # missing = null, never invented
        self.assertEqual(u[0]["type"], "Nuclear")
        self.assertEqual(u[0]["points"][-1][1], 990.0)

    def test_ack_is_no_data(self):
        with self.assertRaises(RuntimeError) as c:
            fetch.parse_entsoe(ACK)
        self.assertIn("No matching data", str(c.exception))

    def test_ec_v2(self):
        o = {"unit": "GW", "series": [{"id": "ro", "name": "Romania"}],
             "data": [{"timestamp": "2026-11-17T00:00:00+01:00", "values": {"ro": 0.5}},
                      {"timestamp": "2026-11-17T00:15:00+01:00", "values": {"ro": None}}]}
        times, cols = fetch.ec_series(o)
        self.assertEqual(cols["Romania"], [500.0, None])

    def test_classify(self):
        c = fetch.classify("Pilot sodium-ion battery plant in Bulgaria", "")
        self.assertIn("Батерии", c["categories"])
        self.assertEqual(c["bg_relevance"], "висока")
        self.assertEqual(c["maturity"], "Пилотна демонстрация")

    def test_rss(self):
        rss = b"<rss><channel><item><title>A &amp; B</title><link>https://x/1</link><pubDate>Mon, 16 Nov 2026 10:00:00 GMT</pubDate><description>&lt;p&gt;Hi&lt;/p&gt;</description></item></channel></rss>"
        it = fetch.parse_feed(rss)[0]
        self.assertEqual(it["title"], "A & B"); self.assertEqual(it["summary"], "Hi")
        self.assertIsNotNone(fetch.parse_date(it["date"]))

    def test_daily_avgs_sofia_day(self):
        pts = [["2026-11-16T22:00Z", 10.0]] * 24   # 00:00 Sofia on the 17th
        self.assertEqual(fetch.daily_avgs(pts)[0][0], "2026-11-17")

    def _quarters(self, start_utc, hours):
        import datetime as dt
        t0 = dt.datetime.fromisoformat(start_utc)
        return [[fetch.iso(t0 + dt.timedelta(minutes=15 * i)), 1.0] for i in range(hours * 4)]

    def test_dst_autumn_25h_day(self):
        # 25.10.2026: Sofia goes from EEST (+3) to EET (+2) -> the local day has 25 hours.
        pts = self._quarters("2026-10-24T21:00+00:00", 25)
        days = fetch.daily_avgs(pts)
        self.assertEqual([d for d, _ in days], ["2026-10-25"])
        self.assertEqual(fetch.day_stats(pts, "2026-10-25")["n"], 100)

    def test_dst_spring_23h_day(self):
        # 29.03.2026: EET (+2) -> EEST (+3) -> the local day has 23 hours.
        pts = self._quarters("2026-03-28T22:00+00:00", 23)
        self.assertEqual(fetch.day_stats(pts, "2026-03-29")["n"], 92)
        self.assertIsNone(fetch.day_stats(pts, "2026-03-30"))

    def test_no_energy_charts_when_entsoe_configured(self):
        old = fetch.TOKEN
        try:
            fetch.TOKEN = "x"
            self.assertFalse(fetch.fallback_allowed())
            fetch.TOKEN = ""
            self.assertTrue(fetch.fallback_allowed())
        finally:
            fetch.TOKEN = old

    def test_hourly_avgs(self):
        pts = [["2026-11-17T10:00Z", 10.0], ["2026-11-17T10:15Z", 20.0], ["2026-11-17T11:00Z", 5.0]]
        self.assertEqual(fetch.hourly_avgs(pts), [["2026-11-17T10Z", 15.0], ["2026-11-17T11Z", 5.0]])


if __name__ == "__main__":
    unittest.main()


class TutorialTest(unittest.TestCase):
    def _feed(self):
        import datetime as dt
        pts, t = [], dt.datetime(2026, 11, 1, 23, 0, tzinfo=dt.timezone.utc)
        while t < dt.datetime(2026, 11, 22, 23, 0, tzinfo=dt.timezone.utc):
            h = t.astimezone(tutorial.SOFIA).hour
            pts.append([t.strftime("%Y-%m-%dT%H:%MZ"), 100.0 + 10 * (h >= 17) - 20 * (2 <= h <= 4)])
            t += dt.timedelta(minutes=15)
        return {"bg": {"prices": {"points": pts, "source": "ENTSO-E"}}, "europe": {"zones": {}}}

    def test_sunday_once_and_archive(self):
        import datetime as dt
        feed = self._feed()
        sat = dt.datetime(2026, 11, 21, 10, 0, tzinfo=dt.timezone.utc)
        r = tutorial.update_lessons(None, feed, [], sat)          # bootstrap: last completed week
        self.assertEqual([l["id"] for l in r["lessons"]], ["2026-W46"])
        self.assertEqual(len(tutorial.update_lessons(r, feed, [], sat)["lessons"]), 1)   # not on Saturday
        early = dt.datetime(2026, 11, 22, 5, 0, tzinfo=dt.timezone.utc)                # 07:00 Sofia
        self.assertEqual(len(tutorial.update_lessons(r, feed, [], early)["lessons"]), 1)
        sun = dt.datetime(2026, 11, 22, 7, 0, tzinfo=dt.timezone.utc)                  # 09:00 Sofia
        r2 = tutorial.update_lessons(r, feed, [], sun)
        self.assertEqual([l["id"] for l in r2["lessons"]], ["2026-W47", "2026-W46"])
        self.assertEqual(r2["lessons"][0]["number"], 2)
        self.assertEqual(len(tutorial.update_lessons(r2, feed, [], sun)["lessons"]), 2)  # once per Sunday

    def test_numbers_from_data(self):
        import datetime as dt
        l = tutorial.build_lesson(self._feed(), [], dt.datetime(2026, 11, 22, 9, 0, tzinfo=dt.timezone.utc), 1)
        self.assertIn("Нямаше часове с отрицателна цена.", l["facts"])
        self.assertTrue(any("около 02:00" in f for f in l["facts"]))
        # 1 MW / 2 MWh, buy 2 h at 80, sell 2 h at 110 with 88 %: 2*110*0.88 - 2*80 = 33.6
        self.assertTrue(l["exercise"]["answer"].startswith("≈ 34 €"))


class Mix30Test(unittest.TestCase):
    def test_daily_generation_and_days(self):
        import datetime as dt
        utc = dt.timezone.utc
        pts = [(dt.datetime(2026, 12, 1, 22, 0, tzinfo=utc) + dt.timedelta(hours=h), 100.0) for h in range(48)]
        s = [{"psr": "B14", "in": True, "resolution": "PT60M", "points": pts},
             {"psr": "B10", "in": False, "resolution": "PT60M", "points": pts}]          # consumption side: ignored
        g = mix30.daily_generation(s, {"B14": "Nuclear"})
        self.assertEqual(g["2026-12-02"]["Nuclear"], 2400.0)                              # 24 h x 100 MW (Sofia day)
        self.assertNotIn("B10", str(g))
        q = [{"psr": "B16", "in": True, "resolution": "PT15M", "points": pts[:4]}]
        self.assertEqual(mix30.daily_generation(q, {"B16": "Solar"})["2026-12-02"]["Solar"], 100.0)  # 4 x 0.25 h
        days = mix30.complete_days(g, dt.datetime(2026, 12, 3, 10, 0, tzinfo=utc))
        self.assertEqual(days, ["2026-12-02"])                                            # today (03.12) excluded

    def test_weather_average(self):
        h = {"time": [f"2026-12-01T{i:02d}:00" for i in range(24)], "temperature_2m": [2.0] * 24,
             "wind_speed_100m": [10.0] * 24, "shortwave_radiation": [50.0] * 24, "cloud_cover": [80] * 24,
             "precipitation": [0.1] * 24}
        w = mix30.daily_weather([{"hourly": h}, {"hourly": dict(h, temperature_2m=[4.0] * 24)}], 2)
        self.assertEqual(list(w), ["2026-12-01"])                                         # 22 h there, 2 h next day
        self.assertEqual(w["2026-12-01"]["temp"], 3.0)


class PriceNowTest(unittest.TestCase):
    def test_value_at(self):
        import datetime as dt
        pts = [["2026-12-15T10:00Z", 100.0], ["2026-12-15T10:15Z", 110.0], ["2026-12-15T10:30Z", 120.0]]
        at = dt.datetime(2026, 12, 15, 10, 20, tzinfo=dt.timezone.utc)
        self.assertEqual(fetch.value_at(pts, at, 15), ("2026-12-15T10:15Z", 110.0))
        self.assertIsNone(fetch.value_at(pts, dt.datetime(2026, 12, 15, 10, 50, tzinfo=dt.timezone.utc), 15))
        self.assertEqual(fetch.value_at(pts[:1], dt.datetime(2026, 12, 15, 10, 50, tzinfo=dt.timezone.utc), 60)[1], 100.0)
