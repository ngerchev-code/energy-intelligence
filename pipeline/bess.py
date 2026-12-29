"""
BESS arbitrage on the Bulgarian day-ahead market: what a battery would have earned each day.

Input: real day-ahead prices of the BG bidding zone (ENTSO-E A44, 15-min since 1.10.2025, earlier hourly) that
fetch.py already downloads (one year once a day, the last 31 days + tomorrow every run). No new requests.

For every complete local day (Europe/Sofia) the optimal schedule is found by dynamic programming with perfect
foresight of that day's prices – the standard upper bound for day-ahead arbitrage:
  battery 1 MW / 2 MWh, round-trip efficiency 88 % (√0.88 on charge and on discharge),
  starts and ends the day empty, at most 1 (or 2) full cycles of discharged energy per day,
  power steps of 0 or ±1 MW per interval (the optimum for a linear problem lies on these vertices).
Not included: grid fees, imbalance, intraday and balancing markets, degradation cost, taxes.
The result is therefore labelled "scenario: perfect day-ahead arbitrage", never a measured revenue.
Standard library only.
"""
from __future__ import annotations

import datetime as dt
from zoneinfo import ZoneInfo

SOFIA = ZoneInfo("Europe/Sofia")
POWER_MW = 1.0
ENERGY_MWH = 2.0
RTE = 0.88
KEEP_DAYS = 400

PARAMS = dict(power_mw=POWER_MW, energy_mwh=ENERGY_MWH, round_trip_eff=RTE, start_end_soc="0",
              cycles=[1, 2], foresight="perfect (day-ahead prices are known the day before)")


def _t(s: str) -> dt.datetime:
    """'2026-12-28T21:15Z', '2026-12-28T21Z' or full ISO -> aware datetime."""
    s = s.replace("Z", "+00:00")
    if len(s) == 19 and s[13] == "+":  # hour only: 2026-12-28T21+00:00
        s = s[:13] + ":00" + s[13:]
    return dt.datetime.fromisoformat(s)


def by_day(points: list) -> dict[str, list[tuple[dt.datetime, float]]]:
    """Group [iso, price] points by Sofia local day, sorted in time."""
    out: dict[str, list] = {}
    for t, v in points:
        if v is None:
            continue
        ts = _t(t)
        out.setdefault(ts.astimezone(SOFIA).date().isoformat(), []).append((ts, float(v)))
    for d in out:
        out[d].sort()
    return out


def complete(day: str, pts: list) -> tuple[bool, int]:
    """A day is complete when it has every interval of that (possibly 23/25 h) local day."""
    if len(pts) < 2:
        return False, 0
    step = int(min((b[0] - a[0]).total_seconds() for a, b in zip(pts, pts[1:])) // 60) or 60
    d = dt.date.fromisoformat(day)
    start = dt.datetime(d.year, d.month, d.day, tzinfo=SOFIA)
    end = start + dt.timedelta(days=1)
    hours = (end.astimezone(dt.timezone.utc) - start.astimezone(dt.timezone.utc)).total_seconds() / 3600
    return len(pts) == int(round(hours * 60 / step)), step


def optimise(prices: list[float], step_min: int, cycles: int) -> tuple[float, list[int]]:
    """Max revenue (EUR) and actions (+1 charge, -1 discharge, 0 idle) for one day.

    State: (state-of-charge level, discharged levels so far). One level = POWER_MW * step hours of stored energy."""
    h = step_min / 60
    e = POWER_MW * h                      # stored energy per interval at full power (MWh)
    levels = int(round(ENERGY_MWH / e))   # SoC levels 0..levels
    max_out = levels * cycles             # discharge budget in levels
    eta = RTE ** 0.5
    neg = float("-inf")
    # value[soc][out] = best revenue so far
    value = [[neg] * (max_out + 1) for _ in range(levels + 1)]
    value[0][0] = 0.0
    choice: list[list[list[tuple[int, int, int]]]] = []
    for p in prices:
        nxt = [[neg] * (max_out + 1) for _ in range(levels + 1)]
        ch = [[(0, 0, 0)] * (max_out + 1) for _ in range(levels + 1)]
        for s in range(levels + 1):
            for o in range(max_out + 1):
                v = value[s][o]
                if v == neg:
                    continue
                # idle
                if v > nxt[s][o]:
                    nxt[s][o], ch[s][o] = v, (s, o, 0)
                # charge: buy e/eta from the grid
                if s < levels:
                    w = v - p * e / eta
                    if w > nxt[s + 1][o]:
                        nxt[s + 1][o], ch[s + 1][o] = w, (s, o, 1)
                # discharge: sell e*eta to the grid
                if s > 0 and o < max_out:
                    w = v + p * e * eta
                    if w > nxt[s - 1][o + 1]:
                        nxt[s - 1][o + 1], ch[s - 1][o + 1] = w, (s, o, -1)
        value = nxt
        choice.append(ch)
    best_o = max(range(max_out + 1), key=lambda o: value[0][o])
    best = value[0][best_o]
    # back-track the schedule
    acts, s, o = [], 0, best_o
    for ch in reversed(choice):
        ps, po, a = ch[s][o]
        acts.append(a)
        s, o = ps, po
    acts.reverse()
    return round(best, 2), acts


def _window(pts, acts, sign) -> str | None:
    """Contiguous blocks of one action as local times, e.g. '02:00–04:00, 13:15–14:00' (at most 3 blocks)."""
    step = pts[1][0] - pts[0][0]
    blocks, start = [], None
    for i, a in enumerate(acts + [0]):
        if a == sign and start is None:
            start = i
        elif a != sign and start is not None:
            blocks.append((pts[start][0], pts[i - 1][0] + step))
            start = None
    if not blocks:
        return None
    txt = [f"{a.astimezone(SOFIA):%H:%M}–{b.astimezone(SOFIA):%H:%M}" for a, b in blocks[:3]]
    return ", ".join(txt) + (" …" if len(blocks) > 3 else "")


def day_result(day: str, pts: list, step: int) -> dict:
    prices = [v for _, v in pts]
    r1, a1 = optimise(prices, step, 1)
    r2, _ = optimise(prices, step, 2)
    return dict(day=day, rev1=r1, rev2=r2, avg=round(sum(prices) / len(prices), 2), min=round(min(prices), 2),
                max=round(max(prices), 2), spread=round(max(prices) - min(prices), 2),
                neg=sum(1 for p in prices if p < 0) * step // 15, res=f"PT{step}M",
                charge=_window(pts, a1, 1), discharge=_window(pts, a1, -1))


def summarise(days: list[dict], today: str) -> dict:
    def tot(rows, k="rev1"):
        return round(sum(r[k] for r in rows), 0)
    month = [r for r in days if r["day"][:7] == today[:7]]
    year = [r for r in days if r["day"][:4] == today[:4]]
    last30 = days[-30:]
    last365 = days[-365:]
    return dict(month=tot(month), month_days=len(month), year=tot(year), year_days=len(year),
                last30=tot(last30), last30_2c=tot(last30, "rev2"),
                last365=tot(last365), last365_2c=tot(last365, "rev2"), last365_days=len(last365),
                per_mw_year=round(tot(last365) / len(last365) * 365, 0) if last365 else None,
                best=max(days, key=lambda r: r["rev1"])["day"] if days else None,
                worst=min(days, key=lambda r: r["rev1"])["day"] if days else None)


def build(prev: dict | None, now: dt.datetime, *point_sets: list, iso=None) -> dict | None:
    """Merge previous days with days computed from the given price point sets (newer sets win)."""
    known = {r["day"]: r for r in (prev or {}).get("days", [])}
    today = now.astimezone(SOFIA).date().isoformat()
    tomorrow = (now.astimezone(SOFIA).date() + dt.timedelta(days=1)).isoformat()
    for points in point_sets:
        if not points:
            continue
        for day, pts in by_day(points).items():
            if day > tomorrow:
                continue
            ok, step = complete(day, pts)
            if ok:
                known[day] = day_result(day, pts, step)
    if not known:
        return prev
    days = sorted(known.values(), key=lambda r: r["day"])[-KEEP_DAYS:]
    hist = [r for r in days if r["day"] <= today]
    return dict(
        generated_at=(iso(now) if iso else now.isoformat()), params=PARAMS,
        source="ENTSO-E (цени ден напред, България)", source_url="https://transparency.entsoe.eu",
        kind="scenario", unit="EUR/ден за 1 MW / 2 MWh",
        license="ENTSO-E Transparency Platform, reuse with attribution",
        note="Сценарий: идеален арбитраж по цените ден напред (цените са известни предния ден). Без мрежови такси, "
             "балансиране, вътрешнодневен пазар, деградация и данъци – горна граница за приходите от арбитраж.",
        tomorrow=known.get(tomorrow), summary=summarise(hist, today), days=days,
    )
