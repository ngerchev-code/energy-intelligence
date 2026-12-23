"""
Energy business: fuels, oil, gas, coal, metals and Bulgarian gas-exchange trades.

Every section carries its own source block (source, URL, kind, unit, resolution, retrieved_at, license).
Sources (all public, no key):
  - EIA (U.S. Energy Information Administration) daily spot prices: Brent, WTI, NY Harbor gasoline and ULSD,
    US Gulf Coast jet fuel, Mont Belvieu propane, Henry Hub gas. Public domain (U.S. government).
  - World Bank Commodity Price Data ("Pink Sheet"), monthly: crude, coal (Australia, South Africa),
    natural gas Europe (TTF), LNG Japan, iron ore, aluminium, copper... CC BY 4.0.
  - European Commission Weekly Oil Bulletin: consumer prices of fuels in Bulgaria and the EU
    with and without taxes. Reuse with attribution (Commission Decision 2011/833/EU).
  - Balkan Gas Hub (Bulgarian gas exchange), public market data: daily volume, number of trades, VWAP,
    BGHSPOT reference price. Public data, free of charge per BGH ("API Services").
  - ENTSOG Transparency Platform: daily physical gas flows at Bulgartransgaz points.

Each section is refreshed only when older than its TTL; on any failure the previous section is kept, so a bad
download never replaces good data. Missing stays null with a reason; nothing is invented.
Standard library only.
"""
from __future__ import annotations

import datetime as dt
import html as htmlmod
import http.cookiejar
import io
import json
import re
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

UA = "EnergyIntelligenceBulgaria/1.0 (+https://github.com/ngerchev-code/energy-intelligence)"

EIA_LEAF = "https://www.eia.gov/dnav/pet/hist/LeafHandler.ashx?n=PET&f=D&s="
EIA_SERIES = [
    # id, code, name (bg), group, unit
    ("brent", "RBRTE", "Петрол Brent (Европа)", "oil", "USD/bbl"),
    ("wti", "RWTC", "Петрол WTI (Кушинг)", "oil", "USD/bbl"),
    ("gasoline", "EER_EPMRU_PF4_Y35NY_DPG", "Бензин RBOB · Ню Йорк", "products", "USD/gal"),
    ("ulsd", "EER_EPD2DXL0_PF4_Y35NY_DPG", "Дизел ULSD · Ню Йорк", "products", "USD/gal"),
    ("jet", "EER_EPJK_PF4_RGC_DPG", "Авиогориво · Мексикански залив", "products", "USD/gal"),
    ("propane", "EER_EPLLPA_PF4_Y44MB_DPG", "Пропан · Мон Белвю", "products", "USD/gal"),
]
EIA_HH = ("henry_hub", "https://www.eia.gov/dnav/ng/hist/rngwhhdD.htm", "Газ Henry Hub (САЩ)", "gas", "USD/MMBtu")

WB_URL = ("https://thedocs.worldbank.org/en/doc/74e8be41ceb20fa0da750cda2f6b9e4e-0050012026/related/"
          "CMO-Historical-Data-Monthly.xlsx")
WB_PAGE = "https://www.worldbank.org/en/research/commodity-markets"
WB_SERIES = [
    # column header in the Pink Sheet, id, name (bg), group
    ("Crude oil, Brent", "wb_brent", "Петрол Brent", "oil"),
    ("Crude oil, Dubai", "wb_dubai", "Петрол Dubai", "oil"),
    ("Crude oil, WTI", "wb_wti", "Петрол WTI", "oil"),
    ("Coal, Australian", "coal_au", "Въглища · Австралия (Нюкасъл)", "coal"),
    ("Coal, South African", "coal_za", "Въглища · Южна Африка (Ричардс Бей)", "coal"),
    ("Natural gas, Europe", "gas_eu", "Газ Европа (TTF)", "gas"),
    ("Liquefied natural gas, Japan", "lng_jp", "LNG Япония", "gas"),
    ("Natural gas, US", "gas_us", "Газ САЩ (Henry Hub)", "gas"),
    ("Iron ore, cfr spot", "iron_ore", "Желязна руда (CFR Китай)", "metals"),
    ("Aluminum", "aluminum", "Алуминий", "metals"),
    ("Copper", "copper", "Мед", "metals"),
    ("Nickel", "nickel", "Никел", "metals"),
    ("Zinc", "zinc", "Цинк", "metals"),
    ("Lead", "lead", "Олово", "metals"),
    ("Urea", "urea", "Урея (торове, от газ)", "chem"),
]

EC_PAGE = "https://energy.ec.europa.eu/data-and-analysis/weekly-oil-bulletin_en"
EC_HISTORY = ("https://energy.ec.europa.eu/document/download/906e60ca-8b6a-44e7-8589-652854d2fd3f_en"
              "?filename=Weekly_Oil_Bulletin_Prices_History_maticni_4web.xlsx")
EC_COUNTRIES = {"BG": "България", "RO": "Румъния", "GR": "Гърция", "EU": "ЕС (средно)"}
EC_PRODUCTS = {"euro95": "Бензин А95", "diesel": "Дизел", "LPG": "Пропан-бутан (LPG)", "heating_oil": "Газьол за отопление"}

BGH_HOME = "https://www.balkangashub.bg/en"
BGH_SPOT = "https://www.balkangashub.bg/ajax/spotMarketData"
BGH_SEGMENTS = {"DA": "Ден напред", "WD": "В рамките на деня"}

ENTSOG_URL = "https://transparency.entsog.eu/api/v1/operationaldatas"
ENTSOG_PAGE = "https://transparency.entsog.eu"

# Hours before a section is fetched again.
TTL = {"eia": 3, "worldbank": 24, "oil_bulletin": 12, "bgh": 1, "gas_flows": 3}


# ---------------------------------------------------------------- helpers

def _get(url: str, timeout=60, data: bytes | None = None, headers: dict | None = None, opener=None) -> bytes:
    req = urllib.request.Request(url, data=data, headers={"User-Agent": UA, **(headers or {})})
    op = opener or urllib.request.build_opener()
    with op.open(req, timeout=timeout) as r:
        return r.read()


def _iso(t: dt.datetime) -> str:
    return t.astimezone(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def _num(x):
    if x is None:
        return None
    if isinstance(x, (int, float)):
        return float(x)
    s = str(x).strip().replace(",", "")
    try:
        return float(s)
    except ValueError:
        return None


def meta(source, url, kind, unit, resolution, now, license, **extra) -> dict:
    return dict(source=source, source_url=url, kind=kind, unit=unit, resolution=resolution,
                retrieved_at=_iso(now), license=license, **extra)


# ---------------------------------------------------------------- minimal XLSX reader (stdlib)

_NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main",
       "r": "http://schemas.openxmlformats.org/officeDocument/2006/relationships"}


def _col(ref: str) -> int:
    n = 0
    for ch in ref:
        if ch.isalpha():
            n = n * 26 + (ord(ch.upper()) - 64)
        else:
            break
    return n - 1


def xlsx_rows(data: bytes, sheet: str) -> list[list]:
    """Rows of one sheet as lists of python values (str/float/None). Dates stay as Excel serial numbers."""
    z = zipfile.ZipFile(io.BytesIO(data))
    shared: list[str] = []
    if "xl/sharedStrings.xml" in z.namelist():
        for si in ET.fromstring(z.read("xl/sharedStrings.xml")).findall("m:si", _NS):
            shared.append("".join(t.text or "" for t in si.iter(f"{{{_NS['m']}}}t")))
    wb = ET.fromstring(z.read("xl/workbook.xml"))
    rels = ET.fromstring(z.read("xl/_rels/workbook.xml.rels"))
    target = None
    for s in wb.find("m:sheets", _NS):
        if s.get("name") == sheet:
            rid = s.get(f"{{{_NS['r']}}}id")
            for rel in rels:
                if rel.get("Id") == rid:
                    target = rel.get("Target")
    if target is None:
        raise KeyError(f"sheet {sheet!r} not found")
    target = target.lstrip("/")
    path = target if target.startswith("xl/") else "xl/" + target
    rows: list[list] = []
    for _, el in ET.iterparse(io.BytesIO(z.read(path))):
        if el.tag != f"{{{_NS['m']}}}row":
            continue
        row: list = []
        for c in el.findall("m:c", _NS):
            i = _col(c.get("r", "A"))
            while len(row) <= i:
                row.append(None)
            t = c.get("t")
            v = c.find("m:v", _NS)
            if t == "s" and v is not None:
                row[i] = shared[int(v.text)]
            elif t == "inlineStr":
                row[i] = "".join(x.text or "" for x in c.iter(f"{{{_NS['m']}}}t"))
            elif v is not None and v.text is not None:
                row[i] = _num(v.text) if t != "str" else v.text
        rows.append(row)
        el.clear()
    return rows


def excel_date(serial: float) -> str:
    return (dt.date(1899, 12, 30) + dt.timedelta(days=int(serial))).isoformat()


# ---------------------------------------------------------------- EIA daily spot (HTML tables)

_MON = {m: i for i, m in enumerate(["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"], 1)}


def parse_eia_daily(page: str, keep_days: int = 400) -> list[list]:
    """EIA 'LeafHandler' daily table -> [[YYYY-MM-DD, value], ...] (oldest first).

    Each row is one week: '2026 Dec-14 to Dec-18' followed by Monday..Friday cells; empty cell = no data."""
    out = []
    for m in re.finditer(r"<td class='B6'>\s*(?:&nbsp;)*\s*(\d{4})\s+(\w{3})-\s*(\d+)\s+to\s+\w{3}-\s*\d+\s*</td>(.*?)</tr>",
                         page, re.S):
        year, mon, day, cells = int(m.group(1)), _MON.get(m.group(2)), int(m.group(3)), m.group(4)
        if not mon:
            continue
        start = dt.date(year, mon, day)
        vals = re.findall(r"<td class='B3'>([^<]*)</td>", cells)
        for i, v in enumerate(vals[:5]):
            x = _num(v.replace("&nbsp;", ""))
            if x is not None:
                out.append([(start + dt.timedelta(days=i)).isoformat(), x])
    out.sort()
    return out[-keep_days:]


def eia(now: dt.datetime) -> dict:
    series = {}
    errors = {}
    for sid, code, name, group, unit in EIA_SERIES + [(EIA_HH[0], None, EIA_HH[2], EIA_HH[3], EIA_HH[4])]:
        url = EIA_LEAF + code if code else EIA_HH[1]
        try:
            pts = parse_eia_daily(_get(url).decode("utf-8", "replace"))
            if not pts:
                raise ValueError("празна таблица")
            series[sid] = dict(name=name, group=group, points=pts,
                               **meta("EIA (U.S. Energy Information Administration)", url, "history",
                                      unit, "P1D", now, "Public domain (U.S. Government work)",
                                      note="Спот цена при затваряне; публикува се с 1–3 работни дни закъснение."))
        except Exception as e:  # keep the others
            errors[sid] = str(e)[:200]
    return {"series": series, "errors": errors}


# ---------------------------------------------------------------- World Bank Pink Sheet (monthly)

def parse_worldbank(data: bytes, months: int = 36) -> tuple[str | None, dict]:
    rows = xlsx_rows(data, "Monthly Prices")
    updated = None
    for r in rows[:6]:
        if r and isinstance(r[0], str) and r[0].startswith("Updated on"):
            updated = r[0].replace("Updated on", "").strip()
    hdr_i = next(i for i, r in enumerate(rows) if r and len(r) > 2 and r[1] == "Crude oil, average")
    hdr, units = rows[hdr_i], rows[hdr_i + 1]
    data_rows = [r for r in rows[hdr_i + 2:] if r and isinstance(r[0], str) and re.match(r"^\d{4}M\d{2}$", r[0])]
    out = {}
    for col_name, sid, name, group in WB_SERIES:
        idx = next((i for i, h in enumerate(hdr) if isinstance(h, str) and h.replace("*", "").strip() == col_name), None)
        if idx is None:
            continue
        unit = str(units[idx] or "").strip("() ").replace("$", "USD").replace("mt", "t")
        pts = []
        for r in data_rows[-months:]:
            v = _num(r[idx]) if idx < len(r) else None
            if v is not None:
                pts.append([f"{r[0][:4]}-{r[0][5:7]}", v])
        if pts:
            out[sid] = dict(name=name, group=group, unit=unit, points=pts)
    return updated, out


def worldbank(now: dt.datetime) -> dict:
    updated, series = parse_worldbank(_get(WB_URL, timeout=90))
    return {"updated": updated, "series": series,
            **meta("World Bank Commodity Price Data (Pink Sheet)", WB_PAGE, "history", "виж серията", "P1M", now,
                   "CC BY 4.0, World Bank",
                   note="Средномесечни цени в щатски долари; обновява се в началото на всеки месец.")}


# ---------------------------------------------------------------- EC Weekly Oil Bulletin

def parse_oil_bulletin(data: bytes, weeks: int = 104) -> dict:
    out = {}
    for sheet, tax in (("Prices with taxes", "with_tax"), ("Prices wo taxes", "wo_tax")):
        rows = xlsx_rows(data, sheet)
        hdr = rows[0]
        date_rows = [r for r in rows[1:] if r and isinstance(r[0], (int, float)) and r[0] > 30000]
        date_rows = date_rows[:weeks]  # newest first in the file
        for cc in EC_COUNTRIES:
            for prod in EC_PRODUCTS:
                key = f"{cc}_price_{'with_tax' if tax == 'with_tax' else 'wo_tax'}_{prod}"
                idx = next((i for i, h in enumerate(hdr) if h == key), None)
                if idx is None:
                    continue
                pts = []
                for r in date_rows:
                    v = _num(r[idx]) if idx < len(r) else None
                    if v is not None and v > 0:
                        pts.append([excel_date(r[0]), round(v / 1000, 4)])  # EUR/1000 l -> EUR/l
                if pts:
                    out.setdefault(cc, {}).setdefault(prod, {})[tax] = sorted(pts)
    return out


def oil_bulletin(now: dt.datetime) -> dict:
    data = parse_oil_bulletin(_get(EC_HISTORY, timeout=120))
    last = max((p[-1][0] for c in data.values() for pr in c.values() for p in pr.values()), default=None)
    return {"countries": EC_COUNTRIES, "products": EC_PRODUCTS, "data": data, "as_of": last,
            **meta("European Commission · Weekly Oil Bulletin", EC_PAGE, "measured", "EUR/l", "P1W", now,
                   "© European Union, reuse with attribution (Decision 2011/833/EU)",
                   note="Средни потребителски цени, докладвани от държавите всеки понеделник; LPG за България е в EUR/l.")}


# ---------------------------------------------------------------- Balkan Gas Hub (Bulgarian gas exchange)

def parse_bgh(rows: list) -> list[dict]:
    out = []
    for r in rows:
        day = r.get("day")
        if not day:
            continue
        vol, idx = _num(r.get("volume")), _num(r.get("reference_price_unrounded") or r.get("reference_price"))
        if vol is None and idx is None:  # future gas day or no trading: no row, never a zero
            continue
        out.append(dict(day=day, volume_mwh=vol, trades=int(_num(r.get("trades_cnt")) or 0),
                        vwap=_num(r.get("vwa_price")), index=idx,
                        change_pct=_num(r.get("relative"))))
    return sorted(out, key=lambda x: x["day"])


def bgh(now: dt.datetime, days: int = 60) -> dict:
    cj = http.cookiejar.CookieJar()
    op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))
    home = _get(BGH_HOME, opener=op).decode("utf-8", "replace")
    tok = re.search(r'name="csrf-token" content="([^"]+)"', home)
    if not tok:
        raise RuntimeError("BGH: няма csrf-token в страницата")
    start = (now - dt.timedelta(days=days)).date().isoformat()
    end = (now + dt.timedelta(days=3)).date().isoformat()
    segs = {}
    for seg, label in BGH_SEGMENTS.items():
        body = urllib.parse.urlencode({"date_from": start, "date_to": end, "type": seg, "currency": "EUR", "year": ""})
        raw = _get(BGH_SPOT, data=body.encode(), opener=op,
                   headers={"X-CSRF-TOKEN": tok.group(1), "X-Requested-With": "XMLHttpRequest", "Referer": BGH_HOME})
        segs[seg] = dict(label=label, days=parse_bgh(json.loads(raw)))
    return {"segments": segs,
            **meta("Balkan Gas Hub EAD", BGH_HOME, "measured", "EUR/MWh; MWh/ден", "P1D", now,
                   "Публични пазарни данни на BGH (безплатни), с посочване на източника",
                   note="Обобщени сделки по газов ден: обем, брой сделки, средно претеглена цена (VWAP) и "
                        "референтна цена BGHSPOT. Отделните сделки са поверителни за членовете на борсата.")}


# ---------------------------------------------------------------- ENTSOG gas flows (Bulgaria)

POINT_BG = {
    "Strandzha 2 (BG) / Malkoclar (TR)": "Странджа 2 · от Турция (TurkStream)",
    "Strandzha (BG) / Malkoclar (TR)": "Странджа · от Турция",
    "Kulata (BG) / Sidirokastron (GR)": "Кулата · Гърция",
    "Stara Zagora": "Стара Загора · IGB (от Гърция)",
    "Negru Voda I (RO) / Kardam (BG)": "Кардам · Румъния",
    "Ruse (BG) / Giurgiu (RO)": "Русе · Гюргево",
    "Kireevo (BG) / Zaychar (RS)": "Киреево · Сърбия (транзит)",
    "Kyustendil (BG) / Zidilovo (MK)": "Кюстендил · С. Македония",
    "Kalotina (BG)/ Dimitrovgrad (RS)": "Калотина · Сърбия",
    "GMS Chiren": "ПГХ Чирен (хранилище)",
    "Aggregated exits Bulgaria": "Потребление в България",
}


def parse_entsog(rows: list) -> list[dict]:
    acc: dict[tuple, dict] = {}
    for x in rows:
        if x.get("operatorKey") != "BG-TSO-0001":
            continue
        v = _num(x.get("value"))
        if v is None:
            continue
        key = (x.get("pointLabel"), x.get("directionKey"))
        day = (x.get("periodFrom") or "")[:10]
        name = POINT_BG.get(key[0], key[0])
        if key[0] == "GMS Chiren":
            name = "ПГХ Чирен · добив от хранилището" if key[1] == "entry" else "ПГХ Чирен · нагнетяване"
        p = acc.setdefault(key, dict(point=key[0], name=name, direction=key[1],
                                     kind=x.get("pointType"), unit="GWh/ден", points={}))
        p["points"][day] = p["points"].get(day, 0.0) + float(v) / 1e6  # kWh/d -> GWh/d
    out = []
    for p in acc.values():
        pts = sorted([d, round(v, 2)] for d, v in p["points"].items() if d)
        if pts and any(v for _, v in pts):
            p["points"] = pts
            out.append(p)
    return sorted(out, key=lambda p: -p["points"][-1][1])


def gas_flows(now: dt.datetime, days: int = 30) -> dict:
    q = urllib.parse.urlencode({"limit": -1, "indicator": "Physical Flow", "periodType": "day",
                                "operatorKey": "BG-TSO-0001",
                                "from": (now - dt.timedelta(days=days)).date().isoformat(),
                                "to": now.date().isoformat(), "timezone": "CET"})
    rows = json.loads(_get(f"{ENTSOG_URL}?{q}", timeout=90)).get("operationaldatas", [])
    return {"points": parse_entsog(rows),
            **meta("ENTSOG Transparency Platform · Bulgartransgaz", ENTSOG_PAGE, "measured", "GWh/ден", "P1D", now,
                   "ENTSOG Transparency Platform, reuse with attribution",
                   note="Физически потоци по газов ден (07:00–07:00 ч.); операторът ги публикува с няколко дни закъснение.")}


# ---------------------------------------------------------------- build

SECTIONS = {"eia": eia, "worldbank": worldbank, "oil_bulletin": oil_bulletin, "bgh": bgh, "gas_flows": gas_flows}


def _age_h(sec: dict | None, now: dt.datetime) -> float:
    try:
        t = dt.datetime.fromisoformat(sec["refreshed_at"].replace("Z", "+00:00"))
        return (now - t).total_seconds() / 3600
    except Exception:
        return 1e9


def build(prev: dict | None, now: dt.datetime, fetchers: dict | None = None, log=print) -> dict:
    """Refresh sections older than their TTL; keep the previous section on failure."""
    prev = prev or {}
    fetchers = fetchers or SECTIONS
    out = {"generated_at": _iso(now), "sections": {}, "errors": {}}
    for name, fn in fetchers.items():
        old = (prev.get("sections") or {}).get(name)
        if old and _age_h(old, now) < TTL.get(name, 6):
            out["sections"][name] = old
            continue
        try:
            sec = fn(now)
            sec["refreshed_at"] = _iso(now)
            out["sections"][name] = sec
        except Exception as e:
            log(f"commodities {name} failed: {e}")
            out["errors"][name] = str(e)[:300]
            if old:
                out["sections"][name] = old
    return out
