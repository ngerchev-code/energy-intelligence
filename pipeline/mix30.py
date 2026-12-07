"""
Energy mix of Bulgaria for the last 30 complete days, with the day-ahead price and the weather of each day.

- Generation per type: ENTSO-E A75 (actual), summed to MWh per Sofia day.
- Price: daily average of the ENTSO-E day-ahead price (from the hourly year file).
- Weather: Open-Meteo, average of the same 6 points as the forecast; for past days Open-Meteo returns its model
  analysis, labelled as such (not station measurements).
Refreshed once a day; on failure the previous file is kept.
"""
from __future__ import annotations

import datetime as dt
import json
from statistics import mean
from zoneinfo import ZoneInfo

SOFIA = ZoneInfo("Europe/Sofia")
DAYS = 30


def _day(t: dt.datetime | str) -> str:
    if isinstance(t, str):
        t = dt.datetime.fromisoformat(t.replace("Z", "+00:00"))
    return t.astimezone(SOFIA).date().isoformat()


def daily_generation(series: list[dict], psr_names: dict) -> dict[str, dict[str, float]]:
    """ENTSO-E series -> {day: {source: MWh}}; energy = MW x interval length; only generation (in-domain) series."""
    out: dict[str, dict[str, float]] = {}
    for s in series:
        if not s.get("in") or not s.get("points"):
            continue
        name = psr_names.get(s["psr"], s["psr"] or "Other")
        hours = {"PT15M": 0.25, "PT30M": 0.5, "PT60M": 1.0}.get(s.get("resolution") or "PT60M", 1.0)
        for t, v in s["points"]:
            d = out.setdefault(_day(t), {})
            d[name] = d.get(name, 0.0) + v * hours
    return out


def complete_days(gen: dict, now: dt.datetime) -> list[str]:
    """Days before today (Sofia) that have generation data; the last DAYS of them."""
    today = now.astimezone(SOFIA).date().isoformat()
    return sorted(d for d in gen if d < today)[-DAYS:]


def daily_prices(hours: list) -> dict[str, float]:
    by: dict[str, list] = {}
    for t, v in hours:
        by.setdefault(_day(t), []).append(v)
    return {d: round(mean(v), 2) for d, v in by.items() if len(v) >= 23}


def daily_weather(data, points: int) -> dict[str, dict]:
    """Open-Meteo multi-location response -> {day: {temp, wind, rad, cloud, precip}} averaged over the points."""
    locs = data if isinstance(data, list) else [data]
    acc: dict[str, dict[str, list]] = {}
    for loc in locs[:points]:
        h = loc["hourly"]
        for i, t in enumerate(h["time"]):
            d = _day(t + "Z")
            a = acc.setdefault(d, {k: [] for k in ("temp", "wind", "rad", "cloud", "precip")})
            for key, src in (("temp", "temperature_2m"), ("wind", "wind_speed_100m"), ("rad", "shortwave_radiation"),
                             ("cloud", "cloud_cover"), ("precip", "precipitation")):
                v = h[src][i]
                if v is not None:
                    a[key].append(v)
    out = {}
    for d, a in acc.items():
        if len(a["temp"]) < 20 * len(locs[:points]):
            continue
        n = len(locs[:points])
        out[d] = {"temp": round(mean(a["temp"]), 1), "wind": round(mean(a["wind"]), 1), "rad": round(mean(a["rad"]), 1),
                  "cloud": round(mean(a["cloud"])), "precip": round(sum(a["precip"]) / n, 1)}
    return out


def build(prev: dict | None, now: dt.datetime, F, hourly_prices: dict | None) -> dict | None:
    """F = the fetch module (entsoe, http_get, ZONES, PSR, WX_POINTS, mark, iso)."""
    today = now.astimezone(SOFIA).date().isoformat()
    if prev and prev.get("built_for") == today and prev.get("days"):
        return prev
    start = (now.astimezone(SOFIA).replace(hour=0, minute=0, second=0, microsecond=0) - dt.timedelta(days=DAYS + 1))
    series = F.entsoe({"documentType": "A75", "processType": "A16", "in_Domain": F.ZONES["BG"][1],
                       "periodStart": F._ts(start), "periodEnd": F._ts(now)}, "generation BG 30d")
    gen = daily_generation(series, F.PSR)
    days = complete_days(gen, now)
    if len(days) < 7:
        return prev
    prices = daily_prices((hourly_prices or {}).get("hours", []))
    lat = ",".join(str(p[1]) for p in F.WX_POINTS)
    lon = ",".join(str(p[2]) for p in F.WX_POINTS)
    wx = {}
    try:
        url = (f"https://api.open-meteo.com/v1/forecast?latitude={lat}&longitude={lon}"
               f"&hourly=temperature_2m,wind_speed_100m,shortwave_radiation,cloud_cover,precipitation"
               f"&timezone=UTC&past_days={DAYS + 2}&forecast_days=1")
        wx = daily_weather(json.loads(F.http_get(url)), len(F.WX_POINTS))
        F.mark("openmeteo", "Open-Meteo", "https://open-meteo.com", True)
    except Exception as e:
        F.log(f"mix30 weather failed: {e}")
    resolution = series[0].get("resolution") if series else None
    rows = [{"date": d, "gen": {k: round(v, 1) for k, v in sorted(gen[d].items())},
             "price": prices.get(d), **(wx.get(d) or {"temp": None, "wind": None, "rad": None, "cloud": None, "precip": None})}
            for d in days]
    return {
        "built_for": today, "retrieved_at": F.iso(now),
        "generation": {"source": "ENTSO-E", "source_url": "https://transparency.entsoe.eu", "kind": "actual",
                       "unit": "MWh/ден", "resolution": resolution, "area": "BG"},
        "price": {"source": "ENTSO-E", "kind": "day-ahead", "unit": "€/MWh (средна за деня)"},
        "weather": {"source": "Open-Meteo", "source_url": "https://open-meteo.com", "kind": "model analysis",
                    "unit": "°C, km/h (100 m), W/m², %, mm", "points": [p[0] for p in F.WX_POINTS],
                    "license": "CC BY 4.0, open-meteo.com"},
        "days": rows,
    }
