"""
Solar and wind capture prices in Bulgaria – the "cannibalisation" of renewables.

For each month of the last year (Europe/Sofia):
  capture price  = Σ(generation × day-ahead price) / Σ generation    (€/MWh the technology actually earned)
  baseload       = time-average day-ahead price                        (€/MWh a flat producer earned)
  capture ratio  = capture / baseload
  zero-or-below  = share of the technology's energy produced while the price was ≤ 0
Inputs (once a day, 3 requests): ENTSO-E A75 actual generation per type for solar (B16) and wind onshore (B19),
and A44 day-ahead prices, each for the last 365 days. The gap baseload − solar capture is the value a battery
next to a PV plant can recover by moving energy into the evening. Standard library only.
"""
from __future__ import annotations

import bisect
import datetime as dt
from zoneinfo import ZoneInfo

SOFIA = ZoneInfo("Europe/Sofia")
UTC = dt.timezone.utc
TECH = {"solar": "B16", "wind": "B19"}
VERSION = 2
MIN_HOURS = 20 * 24  # a month needs at least 20 days of prices to be shown


class Prices:
    def __init__(self, pts: list[tuple[dt.datetime, float]]):
        pts = sorted(pts)
        self.t = [p[0] for p in pts]
        self.v = [p[1] for p in pts]

    def at(self, t: dt.datetime):
        i = bisect.bisect_right(self.t, t) - 1
        if i < 0 or (t - self.t[i]) > dt.timedelta(hours=1):
            return None
        return self.v[i]


def _step_h(points: list[tuple[dt.datetime, float]]) -> float:
    if len(points) < 2:
        return 1.0
    d = min((b[0] - a[0]).total_seconds() for a, b in zip(points[:50], points[1:51]) if b[0] > a[0])
    return d / 3600


def monthly(gen: dict[str, list[tuple[dt.datetime, float]]], prices: list[tuple[dt.datetime, float]]) -> list[dict]:
    pr = Prices(prices)
    months: dict[str, dict] = {}
    # baseload: time-average of the price points per month (each point weighted by its interval)
    ps = sorted(prices)
    for i, (t, v) in enumerate(ps):
        nxt = ps[i + 1][0] if i + 1 < len(ps) else t + ((t - ps[i - 1][0]) if i > 0 else dt.timedelta(hours=1))
        h = min((nxt - t).total_seconds() / 3600, 1.0)
        lt = t.astimezone(SOFIA)
        m = months.setdefault(lt.strftime("%Y-%m"), {"bh": 0.0, "bs": 0.0, "neg_h": 0.0})
        m["bh"] += h; m["bs"] += v * h
        ph = m.setdefault("ph", [[0.0, 0.0] for _ in range(24)])
        ph[lt.hour][0] += v * h; ph[lt.hour][1] += h
        if v < 0:
            m["neg_h"] += h
    for tech, pts in gen.items():
        pts = sorted(pts)
        h = _step_h(pts)
        for t, mw in pts:
            if mw is None or mw <= 0:
                continue
            p = pr.at(t)
            if p is None:
                continue
            lt = t.astimezone(SOFIA)
            m = months.setdefault(lt.strftime("%Y-%m"), {"bh": 0.0, "bs": 0.0, "neg_h": 0.0})
            e = mw * h
            gp = m.setdefault(f"{tech}_ph", [0.0] * 24)
            gp[lt.hour] += e
            m[f"{tech}_mwh"] = m.get(f"{tech}_mwh", 0.0) + e
            m[f"{tech}_rev"] = m.get(f"{tech}_rev", 0.0) + e * p
            if p <= 0:
                m[f"{tech}_neg"] = m.get(f"{tech}_neg", 0.0) + e
    out = []
    for k in sorted(months):
        m = months[k]
        if m["bh"] < MIN_HOURS:  # partial month at the edges of the 365-day window
            continue
        base = m["bs"] / m["bh"]
        days = m["bh"] / 24
        row = dict(month=k, base=round(base, 2), neg_hours=round(m["neg_h"], 2),
                   price_by_hour=[round(s / hh, 1) if hh else None for s, hh in m.get("ph", [])])
        evening = [s / hh for s, hh in m.get("ph", [])[18:22] if hh]
        if evening:
            row["evening"] = round(sum(evening) / len(evening), 2)
        for tech in gen:
            mwh = m.get(f"{tech}_mwh", 0.0)
            if mwh > 0:
                cap = m[f"{tech}_rev"] / mwh
                row[tech] = dict(mwh=round(mwh), capture=round(cap, 2), ratio=round(cap / base * 100, 1) if base else None,
                                 neg_share=round(m.get(f"{tech}_neg", 0.0) / mwh * 100, 1),
                                 mw_by_hour=[round(e / days, 1) for e in m.get(f"{tech}_ph", [0.0] * 24)])
        out.append(row)
    return out


def build(prev: dict | None, now: dt.datetime, fetch_gen, fetch_prices, log=print) -> dict | None:
    if prev and prev.get("v") == VERSION and prev.get("retrieved_at", "")[:10] == now.astimezone(UTC).strftime("%Y-%m-%d"):
        return prev
    end = now.astimezone(SOFIA).replace(hour=0, minute=0, second=0, microsecond=0)
    start = end - dt.timedelta(days=365)
    a, b = start.astimezone(UTC), end.astimezone(UTC)
    try:
        prices = fetch_prices(a, b)
        gen = {tech: fetch_gen(code, a, b) for tech, code in TECH.items()}
    except Exception as e:
        log(f"capture failed: {e}")
        return prev
    gen = {k: v for k, v in gen.items() if v}
    if not prices or not gen:
        return prev
    rows = monthly(gen, prices)
    if not rows:
        return prev
    return dict(v=VERSION, retrieved_at=now.astimezone(UTC).strftime("%Y-%m-%dT%H:%MZ"), period=[start.date().isoformat(), (end - dt.timedelta(days=1)).date().isoformat()],
                months=rows, source="ENTSO-E Transparency Platform (A75 генерация по тип, A44 цени ден напред)",
                source_url="https://transparency.entsoe.eu", kind="history", unit="€/MWh, MWh, %", resolution="P1M (от 15/60-мин. данни)",
                license="ENTSO-E Transparency Platform, reuse with attribution",
                note="Capture price = приходът на технологията по цената ден напред ÷ произведеното. Измерено производство "
                     "на всички соларни/вятърни централи в България, подадено към ENTSO-E (включително оценки на оператора).")
