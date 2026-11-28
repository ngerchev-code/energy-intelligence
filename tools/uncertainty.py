#!/usr/bin/env python3
"""
P90 / P50 / P10 of NPV — the same method as the app (logic/PvBessRisk.kt), with the same random generator,
so both give identical numbers on the same data.

Method (seasonal day bootstrap):
  1. For every real meteorological year m (PVGIS) and every one of the last 365 real price days d, the hourly
     model gives that day's revenue (PV direct, PV shifted, arbitrage). Days are independent (SoC resets daily).
  2. One sample = one random meteorological year + 365 days, each drawn with replacement from the real days of
     the same calendar month. Revenue = sum over the drawn days; NPV from the same finance model.
  3. 1000 samples, fixed seed 42 → reproducible. P90 = NPV exceeded in 90 % of samples (10th percentile).
What it covers: day-to-day price/weather variation and the year-to-year weather. What it does NOT cover:
a change in the overall price level, CAPEX or policy — those are in the scenarios and the sensitivity.

Usage: python tools/uncertainty.py <prices_365.json> <pv_years.json>
"""
import datetime as dt, json, sys
import pvbess_reference as R

MASK = (1 << 64) - 1


class Lcg:
    """64-bit LCG (Knuth MMIX constants); identical in Kotlin."""
    def __init__(self, seed): self.s = seed & MASK

    def next(self, bound):
        self.s = (self.s * 6364136223846793005 + 1442695040888963407) & MASK
        return (self.s >> 33) % bound


def day_revenues(hs, a):
    out, k = {}, 0
    while k < len(hs):
        e = k
        while e < len(hs) and hs[e][0] == hs[k][0]: e += 1
        acc = dict(pv=0, sold=0, rev_pv=0, shift=0, arb=0, curt=0, grid_ch=0, dis=0, dis_pv=0, dis_grid=0)
        R.sim_day(hs[k:e], a, acc)
        out[hs[k][0]] = (acc["rev_pv"], acc["shift"] + acc["arb"])
        k = e
    return out


def run(prices, years, a=R.BASE, samples=1000, seed=42):
    return run_hours([R.hours(prices, s) for s in years["sites"]], a, samples, seed)


def run_hours(hours_per_year, a=R.BASE, samples=1000, seed=42):
    per_year = [day_revenues(hs, a) for hs in hours_per_year]
    days = sorted(per_year[0])
    by_month = {}
    for d in days: by_month.setdefault(dt.date.fromordinal(d).month, []).append(d)
    rng, npvs, revs = Lcg(seed), [], []
    for _ in range(samples):
        m = per_year[rng.next(len(per_year))]
        pv = bess = 0.0
        for d in days:
            pool = by_month[dt.date.fromordinal(d).month]
            x = m[pool[rng.next(len(pool))]]
            pv += x[0]; bess += x[1]
        _, _, n, _ = R.invest({"rev_pv": pv, "shift": bess, "arb": 0.0}, a)
        npvs.append(n); revs.append(pv + bess)
    npvs.sort(); revs.sort()
    q = lambda v, p: v[min(len(v) - 1, int(p * len(v)))]
    return dict(p90=q(npvs, 0.10), p50=q(npvs, 0.50), p10=q(npvs, 0.90), neg=sum(1 for v in npvs if v < 0) / len(npvs),
                rev_p90=q(revs, 0.10), rev_p50=q(revs, 0.50), rev_p10=q(revs, 0.90), years=len(per_year), days=len(days))


if __name__ == "__main__":
    r = run(json.load(open(sys.argv[1])), json.load(open(sys.argv[2])))
    print(f"meteo years={r['years']} days={r['days']} samples=1000 seed=42")
    print(f"NPV  P90={r['p90']:.0f}  P50={r['p50']:.0f}  P10={r['p10']:.0f}  P(NPV<0)={r['neg'] * 100:.1f} %")
    print(f"Revenue year 1  P90={r['rev_p90']:.0f}  P50={r['rev_p50']:.0f}  P10={r['rev_p10']:.0f}")
