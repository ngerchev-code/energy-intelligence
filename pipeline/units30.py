"""
30-day history per large production unit in Bulgaria (ENTSO-E 16.1.D A73, units >= 100 MW).

A73 allows one day per request, so complete local days (Europe/Sofia) are fetched incrementally: each run fills at most
MAX_PER_RUN missing days of the last DAYS and keeps the rest from the previous file. For every unit and day:
  mwh      energy produced (sum of MW × interval)
  max_mw   highest interval output
  on_h     hours with output > 1 MW
  starts   transitions from ≤ 1 MW to > 1 MW inside the day (first interval counts if the previous day ended off)
  rev      market value: Σ MW × BG day-ahead price × interval (ENTSO-E A44), € – what the energy was worth at the
           day-ahead price, not the plant's actual revenue (contracts, balancing, taxes are unknown)
Standard library only.
"""
from __future__ import annotations

import datetime as dt
from zoneinfo import ZoneInfo

SOFIA = ZoneInfo("Europe/Sofia")
UTC = dt.timezone.utc
DAYS = 30
MAX_PER_RUN = 10
ON_MW = 1.0


def day_utc(day: dt.date) -> tuple[dt.datetime, dt.datetime]:
    a = dt.datetime(day.year, day.month, day.day, tzinfo=SOFIA)
    b = a + dt.timedelta(days=1)
    return a.astimezone(UTC), dt.datetime(b.year, b.month, b.day, tzinfo=SOFIA).astimezone(UTC)


def wanted_days(now: dt.datetime) -> list[str]:
    today = now.astimezone(SOFIA).date()
    return [(today - dt.timedelta(days=i)).isoformat() for i in range(DAYS, 0, -1)]


def price_at(prices: list[tuple[dt.datetime, float]], t: dt.datetime):
    """Price of the interval containing t (prices sorted, each valid until the next point)."""
    best = None
    for pt, v in prices:
        if pt <= t:
            best = v
        else:
            break
    return best


def aggregate(series: list[dict], prices: list[tuple[dt.datetime, float]], step_min: int | None = None,
              prev_on: dict | None = None) -> dict[str, dict]:
    """series: [{unit_id, unit_name, psr, points: [(dt, mw)], resolution}] for one day -> per unit aggregates."""
    prices = sorted(prices)
    out: dict[str, dict] = {}
    by: dict[str, dict] = {}
    for s in series:
        uid = s.get("unit_id") or s.get("unit_name")
        if not uid or not s.get("points"):
            continue
        u = by.setdefault(uid, {"name": s.get("unit_name") or uid, "psr": s.get("psr"), "pts": {}, "step": step_min})
        u["pts"].update(dict(s["points"]))
        if u["step"] is None:
            u["step"] = {"PT15M": 15, "PT30M": 30, "PT60M": 60}.get(s.get("resolution"), 60)
    for uid, u in by.items():
        h = u["step"] / 60
        pts = sorted(u["pts"].items())
        mwh = rev = 0.0
        priced = True
        on = 0
        starts = 0
        was_on = (prev_on or {}).get(uid, False)
        mx = 0.0
        for t, mw in pts:
            mw = max(mw or 0.0, 0.0)
            mwh += mw * h
            mx = max(mx, mw)
            p = price_at(prices, t) if prices else None
            if p is None:
                priced = False
            else:
                rev += mw * h * p
            is_on = mw > ON_MW
            if is_on:
                on += 1
                if not was_on:
                    starts += 1
            was_on = is_on
        out[uid] = dict(name=u["name"], psr=u["psr"], mwh=round(mwh, 1), max_mw=round(mx, 1), on_h=round(on * h, 2),
                        starts=starts, rev=round(rev) if priced and prices else None, last_on=was_on)
    return out


def build(prev: dict | None, now: dt.datetime, fetch_units, fetch_prices, psr_name, installed: dict | None = None,
          log=print, max_per_run=MAX_PER_RUN) -> dict | None:
    prev = prev or {}
    days = wanted_days(now)
    store: dict[str, dict] = {d: v for d, v in (prev.get("by_day") or {}).items() if d in days}
    missing = [d for d in days if d not in store]
    for d in missing[-max_per_run:][::-1]:  # newest first, so the recent days come in first
        a, b = day_utc(dt.date.fromisoformat(d))
        try:
            series = fetch_units(a, b)
        except Exception as e:
            log(f"units30 {d}: {e}")
            continue
        if not series:
            continue
        try:
            prices = fetch_prices(a, b)
        except Exception:
            prices = []
        prev_day = (dt.date.fromisoformat(d) - dt.timedelta(days=1)).isoformat()
        prev_on = {k: v.get("last_on", False) for k, v in (store.get(prev_day) or {}).items()}
        store[d] = aggregate(series, prices, prev_on=prev_on)
    if not store:
        return None
    units: dict[str, dict] = {}
    for d in sorted(store):
        for uid, x in store[d].items():
            u = units.setdefault(uid, dict(id=uid, name=x["name"], type=psr_name(x.get("psr")),
                                           installed=(installed or {}).get(uid) or (prev.get("installed") or {}).get(uid), days=[]))
            u["days"].append([d, x["mwh"], x["max_mw"], x["on_h"], x["starts"], x["rev"]])
    inst = dict(prev.get("installed") or {}); inst.update({k: v for k, v in (installed or {}).items() if v})
    return dict(generated_at=now.astimezone(UTC).strftime("%Y-%m-%dT%H:%MZ"), by_day=store, installed=inst,
                days=sorted(store), units=sorted(units.values(), key=lambda u: -sum(x[1] for x in u["days"])),
                columns=["day", "mwh", "max_mw", "on_h", "starts", "rev_eur"],
                source="ENTSO-E Transparency Platform (16.1.D A73, A44)", source_url="https://transparency.entsoe.eu",
                kind="actual", unit="MWh/ден, MW, ч, бр., €", resolution="P1D (от 15-мин. данни)",
                license="ENTSO-E Transparency Platform, reuse with attribution",
                note="Само блоковете ≥ 100 MW. „Пазарна стойност“ = произведеното × цената ден напред; не е действителният "
                     "приход на централата (договори, балансиране и такси не се виждат).")
