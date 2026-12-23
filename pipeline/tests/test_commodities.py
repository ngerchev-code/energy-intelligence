import datetime as dt
import io
import os
import socket
import sys
import unittest
import zipfile

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import commodities as c  # noqa: E402
import ships  # noqa: E402

NOW = dt.datetime(2026, 12, 23, 12, 0, tzinfo=dt.timezone.utc)

EIA_HTML = """<table>
<tr>
 <td class='B6'>&nbsp;&nbsp;2026 Dec- 7 to Dec-11</td>
 <td class='B3'>95.19</td>
 <td class='B3'>101.36</td>
 <td class='B3'></td>
 <td class='B3'>90.83</td>
 <td class='B3'>84.37</td>
 </tr>
 <tr>
 <td class='B6'>&nbsp;&nbsp;2026 Dec-14 to Dec-18</td>
 <td class='B3'>84.28</td>
 <td class='B3'>83.33</td>
 <td class='B3'></td>
 <td class='B3'></td>
 <td class='B3'></td>
 </tr></table>"""


def make_xlsx(sheets: dict) -> bytes:
    """Tiny real XLSX with inline strings and numbers."""
    def col(i):
        s = ""
        i += 1
        while i:
            i, r = divmod(i - 1, 26)
            s = chr(65 + r) + s
        return s
    b = io.BytesIO()
    z = zipfile.ZipFile(b, "w")
    ns = 'xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"'
    rns = 'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"'
    sh = "".join(f'<sheet name="{n}" sheetId="{i+1}" r:id="rId{i+1}"/>' for i, n in enumerate(sheets))
    z.writestr("xl/workbook.xml", f"<workbook {ns} {rns}><sheets>{sh}</sheets></workbook>")
    rels = "".join(f'<Relationship Id="rId{i+1}" Target="worksheets/sheet{i+1}.xml"/>' for i in range(len(sheets)))
    z.writestr("xl/_rels/workbook.xml.rels",
               f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">{rels}</Relationships>')
    for i, rows in enumerate(sheets.values()):
        xr = []
        for ri, row in enumerate(rows):
            cells = []
            for ci, v in enumerate(row):
                ref = f"{col(ci)}{ri+1}"
                if v is None:
                    continue
                if isinstance(v, str):
                    cells.append(f'<c r="{ref}" t="inlineStr"><is><t>{v}</t></is></c>')
                else:
                    cells.append(f'<c r="{ref}"><v>{v}</v></c>')
            xr.append(f'<row r="{ri+1}">{"".join(cells)}</row>')
        z.writestr(f"xl/worksheets/sheet{i+1}.xml", f"<worksheet {ns}><sheetData>{''.join(xr)}</sheetData></worksheet>")
    z.close()
    return b.getvalue()


class EiaTest(unittest.TestCase):
    def test_weekly_rows_to_days(self):
        p = c.parse_eia_daily(EIA_HTML)
        self.assertEqual(p[0], ["2026-12-07", 95.19])
        self.assertIn(["2026-12-10", 90.83], p)
        self.assertNotIn("2026-12-09", [d for d, _ in p])  # empty cell = no data, not zero
        self.assertEqual(p[-1], ["2026-12-15", 83.33])


class WorldBankTest(unittest.TestCase):
    def test_columns_units_months(self):
        rows = [["World Bank Commodity Price Data (The Pink Sheet)"], ["x"], ["y"], ["Updated on December 02, 2026"],
                [None, "Crude oil, average", "Crude oil, Brent", "Coal, South African **", "Iron ore, cfr spot"],
                [None, "($/bbl)", "($/bbl)", "($/mt)", "($/dmtu)"],
                ["2026M10", 108.5, 125, 100, 90.8],
                ["2026M11", 90.8, 95.3, 100.8, "…"]]
        upd, s = c.parse_worldbank(make_xlsx({"Monthly Prices": rows}))
        self.assertEqual(upd, "December 02, 2026")
        self.assertEqual(s["wb_brent"]["points"], [["2026-10", 125.0], ["2026-11", 95.3]])
        self.assertEqual(s["coal_za"]["unit"], "USD/t")
        self.assertEqual(s["iron_ore"]["points"], [["2026-10", 90.8]])  # "…" = missing, not zero


class OilBulletinTest(unittest.TestCase):
    def test_bg_prices_per_litre(self):
        hdr = ["Consumer prices", "CTR", "BG_price_with_tax_euro95", "BG_price_with_tax_diesel"]
        hdr2 = ["Consumer prices", "CTR", "BG_price_wo_tax_euro95", "BG_price_wo_tax_diesel"]
        d1, d2 = 46370, 46363  # 2026-12-14, 2026-12-07
        data = make_xlsx({"Prices with taxes": [hdr, [None, None, "Euro-super 95"], ["Date", None, "1000 l"],
                                                [d1, "BG_", 1411.5, 1725.5], [d2, "BG_", 1427.3, 1757.6]],
                          "Prices wo taxes": [hdr2, [d1, "BG_", 813.2, 1107.6]]})
        out = c.parse_oil_bulletin(data)
        self.assertEqual(out["BG"]["euro95"]["with_tax"], [["2026-12-07", 1.4273], ["2026-12-14", 1.4115]])
        self.assertEqual(out["BG"]["diesel"]["wo_tax"], [["2026-12-14", 1.1076]])


class BghTest(unittest.TestCase):
    def test_rows(self):
        rows = [{"day": "2026-12-23", "volume": 58012, "reference_price": "62.90", "relative": "-5.04", "vwa_price": "62.91",
                 "trades_cnt": 191, "reference_price_unrounded": "62.90090"},
                {"day": "2026-12-22", "volume": 61662, "reference_price": "65.96", "relative": "-5.09", "vwa_price": "66.25",
                 "trades_cnt": 290, "reference_price_unrounded": "65.96201"},
                {"day": "2026-12-25", "volume": "-", "reference_price": "-", "trades_cnt": "-", "vwa_price": "-"}]
        p = c.parse_bgh(rows)
        self.assertEqual(p[0]["day"], "2026-12-22")
        self.assertEqual(p[1], dict(day="2026-12-23", volume_mwh=58012.0, trades=191, vwap=62.91, index=62.9009, change_pct=-5.04))


class EntsogTest(unittest.TestCase):
    def test_bg_points_gwh(self):
        rows = [{"operatorKey": "BG-TSO-0001", "pointLabel": "Strandzha 2 (BG) / Malkoclar (TR)", "directionKey": "entry",
                 "pointType": "x", "periodFrom": "2026-12-16T08:00:00+01:00", "value": 549758124},
                {"operatorKey": "BG-TSO-0001", "pointLabel": "GMS Chiren", "directionKey": "entry",
                 "periodFrom": "2026-12-16T08:00:00+01:00", "value": ""},
                {"operatorKey": "TAP", "pointLabel": "Kipoi", "directionKey": "entry", "periodFrom": "2026-12-16", "value": 1}]
        p = c.parse_entsog(rows)
        self.assertEqual(len(p), 1)
        self.assertEqual(p[0]["name"], "Странджа 2 · от Турция (TurkStream)")
        self.assertEqual(p[0]["points"], [["2026-12-16", 549.76]])


class BuildTest(unittest.TestCase):
    def test_ttl_and_keep_on_failure(self):
        fresh = {"refreshed_at": "2026-12-23T11:30:00Z", "v": 1}
        old = {"refreshed_at": "2026-12-20T00:00:00Z", "v": 2}
        calls = []

        def ok(now):
            calls.append("ok")
            return {"v": 3}

        def bad(now):
            calls.append("bad")
            raise RuntimeError("down")
        prev = {"sections": {"bgh": fresh, "eia": old, "worldbank": old}}
        out = c.build(prev, NOW, {"bgh": ok, "eia": ok, "worldbank": bad}, log=lambda *a: None)
        self.assertEqual(out["sections"]["bgh"]["v"], 1)  # within TTL: not fetched
        self.assertEqual(out["sections"]["eia"]["v"], 3)
        self.assertEqual(out["sections"]["worldbank"]["v"], 2)  # failure keeps the previous data
        self.assertIn("worldbank", out["errors"])
        self.assertEqual(calls, ["ok", "bad"])


class ShipsTest(unittest.TestCase):
    def test_static_then_position_and_prune(self):
        reg, tr = {}, {}
        t = dt.datetime(2026, 12, 23, 10, 0, tzinfo=dt.timezone.utc)
        ships.apply({"MessageType": "PositionReport", "MetaData": {"MMSI": 1},
                     "Message": {"PositionReport": {"Latitude": 43.1, "Longitude": 28.0}}}, reg, tr, t)
        self.assertEqual(tr, {})  # unknown ship: no position kept
        ships.apply({"MessageType": "ShipStaticData", "MetaData": {"MMSI": 1},
                     "Message": {"ShipStaticData": {"Type": 84, "Name": "GASLOG ATHENS LNG", "Destination": "ALEXANDROUPOLIS",
                                                    "Dimension": {"A": 250, "B": 40}}}}, reg, tr, t)
        ships.apply({"MessageType": "ShipStaticData", "MetaData": {"MMSI": 2},
                     "Message": {"ShipStaticData": {"Type": 70, "Name": "CARGO"}}}, reg, tr, t)
        self.assertEqual(list(reg), ["1"])
        self.assertEqual(reg["1"]["kind"], "lng")
        self.assertEqual(reg["1"]["length_m"], 290)
        ships.apply({"MessageType": "PositionReport", "MetaData": {"MMSI": 1},
                     "Message": {"PositionReport": {"Latitude": 40.8, "Longitude": 25.9, "Sog": 12.1, "Cog": 30}}}, reg, tr, t)
        self.assertEqual(tr["1"][0][1:3], [40.8, 25.9])
        ships.prune(reg, tr, t + dt.timedelta(hours=49))
        self.assertEqual(tr, {})
        self.assertIn("1", reg)

    def test_classify(self):
        self.assertEqual(ships.classify("NORDIC SPIRIT", "NOVOROSSIYSK", 80), "oil")
        self.assertEqual(ships.classify("BW LPG STAR", "", 84), "lpg")
        self.assertEqual(ships.classify("MARAN GAS", "REVITHOUSSA", 84), "lng")

    def test_no_key_is_honest(self):
        out = ships.build(None, NOW, "")
        self.assertEqual(out["status"], "no_key")
        self.assertEqual(out["ships"], [])

    def test_websocket_frames(self):
        a, b = socket.socketpair()
        try:
            # server -> client: unmasked text frame split in two fragments, then a ping, then close
            a.sendall(bytes([0x01, 3]) + b'{"x' + bytes([0x89, 1]) + b"p" + bytes([0x80, 3]) + b'":1' + bytes([0x81, 1]) + b"}"
                      + bytes([0x88, 0]))
            r = ships.Reader(b)
            msgs = list(r.messages(b))
            self.assertEqual(msgs, [b"{\"x\":1", b"}"])
            pong = a.recv(64)
            self.assertEqual(pong[0], 0x8A)  # client answered the ping
        finally:
            a.close()
            b.close()
        f = ships.ws_frame(b"hi", mask_key=b"\x01\x02\x03\x04")
        self.assertEqual(f[:2], bytes([0x81, 0x82]))
        self.assertEqual(bytes(x ^ k for x, k in zip(f[6:], b"\x01\x02")), b"hi")


if __name__ == "__main__":
    unittest.main()
