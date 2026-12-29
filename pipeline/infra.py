"""
Every energy object in Bulgaria from OpenStreetMap (Overpass API), refreshed once a day:
power plants of all kinds (solar, wind, hydro, gas, coal, nuclear, biomass, waste, battery), individual wind
turbines, gas and oil pipelines with their real routes, compressor and metering stations, the refinery,
the oil terminal and the Chiren storage site.

Licence: © OpenStreetMap contributors, ODbL 1.0 – shown with attribution in the app. OSM is crowd-sourced: a
missing capacity stays null ("не е обявено"); an object missing from OSM is missing here (stated in the app).
On any failure the previous file is kept. Standard library only.
"""
from __future__ import annotations

import datetime as dt
import json
import math
import urllib.parse
import urllib.request

UA = "EnergyIntelligenceBulgaria/1.0 (+https://github.com/ngerchev-code/energy-intelligence)"
OVERPASS = ["https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter"]
TTL_H = 24

Q_PLANTS = """[out:json][timeout:180];
area["ISO3166-1"="BG"][admin_level=2]->.bg;
(nwr["power"="plant"](area.bg);
 node["power"="generator"]["generator:source"="wind"](area.bg);
 nwr["power"="generator"]["generator:source"="battery"](area.bg););
out center tags qt;"""

Q_GAS = """[out:json][timeout:180];
area["ISO3166-1"="BG"][admin_level=2]->.bg;
(way["man_made"="pipeline"]["substance"~"gas|oil"](area.bg);
 nwr["man_made"="gas_compressor_station"](area.bg);
 nwr["pipeline"="substation"](area.bg);
 nwr["industrial"~"refinery|oil|gas_storage"](area.bg);
 node["place"]["name"="Чирен"](area.bg););
out geom tags qt;"""


def _iso(t: dt.datetime) -> str:
    return t.astimezone(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def overpass(q: str) -> list:
    last = None
    for url in OVERPASS:
        try:
            req = urllib.request.Request(url, data=urllib.parse.urlencode({"data": q}).encode(), headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=240) as r:
                return json.loads(r.read())["elements"]
        except Exception as e:  # try the mirror
            last = e
    raise RuntimeError(f"Overpass: {last}")


def mw(v) -> float | None:
    """'60.4 MW' / '3 MW' / '500 kW' / '1.2 GW' -> MW; 'yes'/'no'/None -> None."""
    if not v or not isinstance(v, str):
        return None
    s = v.strip().lower().replace(",", ".")
    for unit, k in (("gw", 1000.0), ("mw", 1.0), ("kw", 0.001), ("w", 1e-6)):
        if s.endswith(unit):
            try:
                return round(float(s[: -len(unit)].strip()) * k, 3)
            except ValueError:
                return None
    try:
        return round(float(s) / 1e6, 3)  # bare number in W per OSM convention
    except ValueError:
        return None


def center(e: dict) -> tuple[float, float] | None:
    if "lat" in e and "lon" in e:
        return e["lat"], e["lon"]
    if "center" in e:
        return e["center"]["lat"], e["center"]["lon"]
    b = e.get("bounds")
    if b:
        return (b["minlat"] + b["maxlat"]) / 2, (b["minlon"] + b["maxlon"]) / 2
    g = e.get("geometry")
    if g:
        return sum(p["lat"] for p in g) / len(g), sum(p["lon"] for p in g) / len(g)
    return None


KINDS = {"solar": "solar", "wind": "wind", "hydro": "hydro", "gas": "gas", "coal": "coal", "nuclear": "nuclear",
         "biomass": "biomass", "biogas": "biomass", "waste": "waste", "battery": "battery", "oil": "oil"}


def kind_of(t: dict) -> str:
    src = (t.get("plant:source") or t.get("generator:source") or "").lower()
    for part in src.replace(",", ";").split(";"):
        if part.strip() in KINDS:
            return KINDS[part.strip()]
    return "other"


def parse_plants(elements: list) -> list[dict]:
    out = []
    for e in elements:
        t = e.get("tags") or {}
        c = center(e)
        if not c:
            continue
        turbine = t.get("power") == "generator" and kind_of(t) == "wind"
        out.append(dict(
            id=f"{e['type'][0]}{e['id']}", k=kind_of(t), t=1 if turbine else 0,
            n=t.get("name:bg") or t.get("name"), op=t.get("operator"),
            mw=mw(t.get("plant:output:electricity") or t.get("generator:output:electricity")),
            heat=mw(t.get("plant:output:hot_water")), start=t.get("start_date"),
            meth=t.get("plant:method") or t.get("generator:method"), man=t.get("manufacturer"), model=t.get("model"),
            wd=t.get("wikidata"), eic=t.get("ref:EU:ENTSOE_EIC"),
            la=round(c[0], 5), lo=round(c[1], 5)))
    return out


def simplify(coords: list[tuple[float, float]], tol: float = 0.004) -> list[list[float]]:
    """Drop points closer than tol degrees to the last kept one (keeps the route shape, shrinks the file)."""
    if not coords:
        return []
    kept = [coords[0]]
    for p in coords[1:-1]:
        if math.hypot(p[0] - kept[-1][0], p[1] - kept[-1][1]) >= tol:
            kept.append(p)
    if len(coords) > 1:
        kept.append(coords[-1])
    return [[round(lo, 4), round(la, 4)] for lo, la in kept]


def parse_gas(elements: list) -> tuple[list[dict], list[dict]]:
    pipes, fac = [], []
    for e in elements:
        t = e.get("tags") or {}
        if t.get("man_made") == "pipeline" and e.get("geometry"):
            pts = [(p["lon"], p["lat"]) for p in e["geometry"] if p]
            pipes.append(dict(s="oil" if "oil" in (t.get("substance") or "") else "gas", n=t.get("name"), op=t.get("operator"),
                              d=t.get("diameter"), c=simplify(pts)))
            continue
        c = center(e)
        if not c:
            continue
        if t.get("place") and t.get("name") == "Чирен":
            fac.append(dict(k="storage", n="ПГХ „Чирен“ (с. Чирен)", op="Булгартрансгаз ЕАД", la=round(c[0], 5), lo=round(c[1], 5), key="chiren"))
        elif t.get("industrial") == "refinery":
            fac.append(dict(k="refinery", n=t.get("name") or "Рафинерия", op=t.get("operator"), la=round(c[0], 5), lo=round(c[1], 5), key="neftochim"))
        elif t.get("industrial") in ("oil", "gas_storage"):
            fac.append(dict(k="oil_terminal" if t.get("industrial") == "oil" else "storage", n=t.get("name"), op=t.get("operator"),
                            la=round(c[0], 5), lo=round(c[1], 5)))
        elif t.get("man_made") == "gas_compressor_station" or "компресорна" in (t.get("name") or "").lower():
            fac.append(dict(k="compressor", n=t.get("name"), op=t.get("operator"), la=round(c[0], 5), lo=round(c[1], 5)))
        elif t.get("pipeline") == "substation":
            fac.append(dict(k="metering", n=t.get("name"), op=t.get("operator"), la=round(c[0], 5), lo=round(c[1], 5)))
    return pipes, fac


def _age_h(prev: dict | None, now: dt.datetime) -> float:
    try:
        return (now - dt.datetime.fromisoformat(prev["retrieved_at"].replace("Z", "+00:00"))).total_seconds() / 3600
    except Exception:
        return 1e9


def build(prev: dict | None, now: dt.datetime, fetch=overpass, log=print) -> dict | None:
    if prev and _age_h(prev, now) < TTL_H:
        return prev
    try:
        plants = parse_plants(fetch(Q_PLANTS))
        pipes, fac = parse_gas(fetch(Q_GAS))
    except Exception as e:
        log(f"infra failed: {e}")
        return prev
    return dict(retrieved_at=_iso(now), source="OpenStreetMap (Overpass API)", source_url="https://www.openstreetmap.org",
                license="© OpenStreetMap contributors, ODbL 1.0", kind="registry",
                note="Обектите и мощностите са от OpenStreetMap (доброволна база). Липсваща мощност = не е обявена; "
                     "обект, който не е въведен в OSM, липсва и тук.",
                plants=plants, pipelines=pipes, facilities=fac)
