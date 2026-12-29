"""
CO2 price and clean spreads for Bulgaria.

EUA price: official EU ETS primary auctions on EEX (auction clearing price, EUR/tCO2), the yearly
"Emission Spot Primary Market Auction Report" xlsx published by EEX (public, free). Several auctions on one day
are merged volume-weighted.

Spreads (daily, Bulgarian day-ahead), from data the feed already has:
  power  = ENTSO-E A44 BG day-ahead daily average (feed/bess.json "avg")
  gas    = Balkan Gas Hub day-ahead VWAP (feed/commodities.json, bgh.DA)
  EUA    = last auction price on or before the day (at most 7 days old)
  clean spark spread  = power − gas/η_gas − EUA·EF_gas/η_gas        (η_gas 50 %, EF 0.202 t/MWh_th)
  lignite CO2 cost    = EUA · EF_lig                                 (EF_lig 1.10 t/MWh_e, Maritsa East order)
  lignite margin before fuel = power − lignite CO2 cost              (lignite fuel cost is not published)
The efficiencies and emission factors are stated assumptions → spreads are labelled "сценарий".
Standard library only.
"""
from __future__ import annotations

import datetime as dt
import io
import zipfile

import commodities as cm

URL = "https://public.eex-group.com/eex/eua-auction-report/emission-spot-primary-market-auction-report-{y}-data.xlsx"
PAGE = "https://www.eex.com/en/markets/environmentals/eu-ets1-eu-ets2-auctions/eu-ets1-auctions"
TTL_H = 6
ETA_GAS, EF_GAS, EF_LIG = 0.50, 0.202, 1.10
PARAMS = dict(eta_gas=ETA_GAS, ef_gas_t_per_mwh_th=EF_GAS, ef_lignite_t_per_mwh_e=EF_LIG, eua_max_age_days=7)


def parse_report(data: bytes) -> list[dict]:
    """Auctions from one yearly EEX report: date, price, volume, name (successful auctions only)."""
    z = zipfile.ZipFile(io.BytesIO(data))
    wb = cm.ET.fromstring(z.read("xl/workbook.xml"))
    sheet = wb.find("m:sheets", cm._NS)[0].get("name")
    out = []
    head = None
    for r in cm.xlsx_rows(data, sheet):
        cells = [c.strip() if isinstance(c, str) else c for c in r]
        if head is None:
            if "Date" in cells and any(isinstance(c, str) and c.startswith("Auction Price") for c in cells):
                head = {c: i for i, c in enumerate(cells) if isinstance(c, str)}
            continue
        def g(k):
            i = next((v for h, v in head.items() if h.startswith(k)), None)
            return cells[i] if i is not None and i < len(cells) else None
        d, p = g("Date"), g("Auction Price")
        if not isinstance(d, (int, float)) or not isinstance(p, (int, float)):
            continue
        if str(g("Status") or "successful").lower() != "successful":
            continue
        out.append(dict(day=cm.excel_date(d), price=float(p), volume=float(g("Auction Volume") or 0), name=str(g("Auction Name") or "")))
    return out


def daily(auctions: list[dict]) -> list[list]:
    """[[day, vwap price, total volume]] sorted by day."""
    by: dict[str, list] = {}
    for a in auctions:
        by.setdefault(a["day"], []).append(a)
    out = []
    for d in sorted(by):
        l = by[d]
        vol = sum(a["volume"] for a in l)
        px = sum(a["price"] * a["volume"] for a in l) / vol if vol > 0 else sum(a["price"] for a in l) / len(l)
        out.append([d, round(px, 2), round(vol)])
    return out


def eua_on(points: list[list], day: str, max_age=7):
    best = None
    for d, p, _ in points:
        if d <= day:
            best = (d, p)
        else:
            break
    if best is None:
        return None
    age = (dt.date.fromisoformat(day) - dt.date.fromisoformat(best[0])).days
    return best[1] if age <= max_age else None


def spreads(power_days: list[dict], gas_days: list[dict], eua: list[list]) -> list[dict]:
    gas = {g["day"]: g.get("vwap") for g in gas_days if g.get("vwap") is not None}
    out = []
    for p in power_days:
        d, pw = p.get("day"), p.get("avg")
        if d is None or pw is None:
            continue
        e = eua_on(eua, d)
        if e is None:
            continue
        co2_gas = e * EF_GAS / ETA_GAS
        g = gas.get(d)
        row = dict(day=d, power=round(pw, 2), eua=round(e, 2), co2_lig=round(e * EF_LIG, 2),
                   lig_margin=round(pw - e * EF_LIG, 2), gas=None, css=None, co2_gas=round(co2_gas, 2))
        if g is not None:
            row.update(gas=round(g, 2), css=round(pw - g / ETA_GAS - co2_gas, 2))
        out.append(row)
    return out


def _age_h(prev: dict | None, now: dt.datetime) -> float:
    try:
        t = dt.datetime.fromisoformat(prev["eua"]["refreshed_at"].replace("Z", "+00:00"))
        return (now - t).total_seconds() / 3600
    except Exception:
        return 1e9


def build(prev: dict | None, now: dt.datetime, power_days: list[dict] | None, gas_days: list[dict] | None,
          get=cm._get, log=print) -> dict | None:
    prev = prev or {}
    eua_sec = prev.get("eua")
    if eua_sec is None or _age_h(prev, now) >= TTL_H:
        auctions, errs = [], []
        for y in (now.year - 1, now.year):
            try:
                auctions += parse_report(get(URL.format(y=y)))
            except Exception as e:
                errs.append(f"{y}: {str(e)[:120]}")
        if auctions:
            eua_sec = dict(points=daily(auctions)[-400:], last_auction=max(auctions, key=lambda a: a["day"]),
                           **cm.meta("EEX – EU ETS primary auctions (EUA)", PAGE, "measured", "EUR/tCO2", "P1D (дни с търг)", now,
                                     "Публичен доклад на EEX за първичните търгове, с посочване на източника",
                                     note="Цена на изчистване на официалните търгове за квоти EU ETS1. Няма търгове в почивни дни и около Коледа."),
                           refreshed_at=cm._iso(now))
        else:
            log(f"carbon eua failed: {errs}")
    if eua_sec is None:
        return None
    rows = spreads(power_days or [], gas_days or [], eua_sec["points"])
    keep = {r["day"]: r for r in prev.get("spreads", {}).get("days", [])}
    keep.update({r["day"]: r for r in rows})
    days = [keep[d] for d in sorted(keep)][-400:]
    return dict(generated_at=cm._iso(now), eua=eua_sec,
                spreads=dict(days=days, params=PARAMS,
                             **cm.meta("Изчислено: ENTSO-E (ток) + Balkan Gas Hub (газ) + EEX (CO₂)",
                                       "https://transparency.entsoe.eu", "scenario", "EUR/MWh", "P1D", now,
                                       "Изчислено от публични данни",
                                       note="Сценарий с допускания: газова централа с КПД 50 %, 0,202 tCO₂/MWh газ; "
                                            "лигнит 1,10 tCO₂/MWh ток. Цената на лигнита не е публична – показан е марж преди гориво.")))
