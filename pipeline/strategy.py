#!/usr/bin/env python3
"""
Energy Intelligence Bulgaria - strategic modules (server side).

  radar.json  - Energy Investment Radar: BESS / PV / wind / grid project news for Bulgaria and
                Southeast Europe, with capacity, money and stage extracted automatically from the
                original headline and summary. Every item links to its source.
  forums.json - Strategic Forum Radar: the curated list in data/forums.json, plus days left,
                relevance score and a daily link check.
  lab.json    - BESS Investment Lab market indicators from the real ENTSO-E prices of the last
                12 months: daily spreads by duration, monthly profile, negative-price hours and a
                simple gross arbitrage indicator.

Nothing here invents a number. Extraction is rule-based and labelled as such; missing values
stay null. Standard library only.
"""
from __future__ import annotations

import datetime as dt
import hashlib
import json
import os
import re
from statistics import mean, median
from zoneinfo import ZoneInfo

UTC = dt.timezone.utc
SOFIA = ZoneInfo("Europe/Sofia")
HERE = os.path.dirname(os.path.abspath(__file__))
FORUMS_FILE = os.path.join(HERE, "..", "data", "forums.json")

# ---------------------------------------------------------------- Investment Radar

# Extra feeds that focus on Bulgaria / Southeast Europe (the general feeds of fetch.py are reused too).
RADAR_FEEDS = [
    ("bgen_bg", "Balkan Green Energy News – Bulgaria", "https://balkangreenenergynews.com/tag/bulgaria/feed/", "industry"),
    ("bgen", "Balkan Green Energy News", "https://balkangreenenergynews.com/feed/", "industry"),
]
# Older pages of the Bulgaria feed (WordPress ?paged=N), read once a day to cover the radar window.
DEEP_PAGES = range(2, 9)

BG_WORDS = ["bulgaria", "bulgarian", "sofia", "plovdiv", "varna", "burgas", "pleven", "ruse", "stara zagora",
            "kozloduy", "chaira", "maritsa", "eso ead", "nek ", "bulgargaz", "bulgartransgaz", "lovech",
            "vratsa", "dobrich", "shumen", "haskovo", "yambol", "veliko tarnovo", "pazardzhik"]
SEE_WORDS = {"Румъния": ["romania", "romanian"], "Гърция": ["greece", "greek"], "Сърбия": ["serbia", "serbian"],
             "Сев. Македония": ["north macedonia", "macedonian"], "Турция": ["turkey", "türkiye", "turkish"],
             "Хърватия": ["croatia", "croatian"], "Словения": ["slovenia"], "Унгария": ["hungary", "hungarian"],
             "Албания": ["albania"], "Черна гора": ["montenegro"], "Босна и Херцеговина": ["bosnia"],
             "Молдова": ["moldova"]}

TECH = [  # (label, keywords) - order matters only for the primary label
    ("BESS", ["battery", "batteries", "bess", "energy storage", "storage system", "storage facility", "storage project"]),
    ("PV", ["solar", "photovoltaic", " pv ", "mwp", "agrivoltaic"]),
    ("Вятър", ["wind farm", "wind park", "wind power", "wind project", "turbine", "onshore wind", "offshore wind"]),
    ("ПАВЕЦ", ["pumped storage", "pumped hydro", "chaira"]),
    ("Водород", ["hydrogen", "electrolys"]),
    ("Мрежа", ["transmission", "interconnector", "substation", "grid connection", "power line", "kv line", "eso "]),
    ("Ядрена", ["nuclear", "kozloduy", "reactor", "smr"]),
    ("Газ", ["gas-fired", "ccgt", "lng", "gas pipeline", "gas power"]),
    ("Производство", ["factory", "manufacturing plant", "gigafactory", "assembly plant"]),
]
STAGES = [  # strongest / latest stage first
    ("Въведен в експлоатация", ["commissioned", "commissions", "inaugurat", "operational", "begins operation",
                                "starts operation", "connected to the grid", "switched on", "inaugurates", "launches production",
                                "opens factory", "opens plant", "installs", "installed", "completes", "completed"]),
    ("Строителство", ["under construction", "construction begins", "breaks ground", "groundbreaking",
                      "starts construction", "begins construction", "construction of"]),
    ("Финансиране / FID", ["final investment decision", "fid", "loan", "financing", "financial close", "secures",
                           "raises", "bond", "ebrd", "eib "]),
    ("Сделка (M&A)", ["acquires", "acquisition", "buys", "sells", "stake in", "takes over", "merger"]),
    ("Договор / доставка", ["contract", "supply agreement", "epc", "selected", "awarded", "order for", "ppa", "tolling"]),
    ("Търг / програма", ["tender", "auction", "grant", "subsid", "recovery plan", "restore", "call for", "scheme"]),
    ("Разрешителни", ["permit", "approval", "approved", "environmental impact", "zoning", "connection agreement"]),
    ("Обявен", ["plans", "planned", "announces", "proposed", "to build", "will build", "project", "pipeline"]),
]
POLICY_WORDS = ["tax", "regulation", "regulator", "law", "levy", "tariff", "ewrc", "kevr", "ministry", "minister",
                "government", "parliament", "market rules", "fee"]

_NUM = r"(\d{1,3}(?:[ ,]\d{3})+|\d+(?:[.,]\d+)?)"


def _num(s: str) -> float:
    s = s.strip()
    if re.fullmatch(r"\d{1,3}(?:[ ,]\d{3})+", s):
        return float(re.sub(r"[ ,]", "", s))
    return float(s.replace(",", "."))


def extract_capacity(text: str) -> tuple[float | None, float | None]:
    """Largest power (MW) and energy (MWh) figure mentioned. GW/GWh are converted."""
    mw, mwh = [], []
    for m in re.finditer(_NUM + r"\s*(GWh|GWp|GW|MWh|MWp|MWac|MWdc|MW)\b", text, flags=re.I):
        v = _num(m.group(1))
        u = m.group(2).lower()
        if u in ("gwh", "mwh") and re.match(r"[^.;]{0,40}?\b(annually|per year|a year|each year|/year|per annum)",
                                             text[m.end():], flags=re.I):
            continue  # yearly generation, not storage capacity
        if u == "gwh":
            mwh.append(v * 1000)
        elif u == "mwh":
            mwh.append(v)
        elif u in ("gw", "gwp"):
            mw.append(v * 1000)
        else:
            mw.append(v)
    return (max(mw) if mw else None, max(mwh) if mwh else None)


_MONEY = [
    (r"(?:eur|€|euro)\s*" + _NUM + r"\s*(billion|bn|million|mln|m)\b", "EUR"),
    (_NUM + r"\s*(billion|bn|million|mln|m)\s*(?:euros?|eur)\b", "EUR"),
    (r"(?:usd|us\$|\$)\s*" + _NUM + r"\s*(billion|bn|million|mln|m)\b", "USD"),
    (_NUM + r"\s*(billion|bn|million|mln|m)\s*(?:dollars|usd)\b", "USD"),
    (r"(?:bgn)\s*" + _NUM + r"\s*(billion|bn|million|mln|m)\b", "BGN"),
    (_NUM + r"\s*(billion|bn|million|mln|m)\s*(?:leva|bgn)\b", "BGN"),
]


def extract_money(text: str) -> tuple[float | None, str | None]:
    """Largest money amount, in millions of the stated currency."""
    best = None
    t = text.lower()
    for pat, cur in _MONEY:
        for m in re.finditer(pat, t):
            v = _num(m.group(1))
            mult = 1000.0 if m.group(2) in ("billion", "bn") else 1.0
            val = v * mult
            if best is None or (cur == best[1] and val > best[0]) or (best[1] != "EUR" and cur == "EUR"):
                best = (val, cur)
    return best if best else (None, None)


def _has(t: str, words) -> bool:
    """Keyword match at a word start; short keywords (<= 4 letters) must also end at a word boundary."""
    for w in words:
        k = w.strip()
        tail = r"(?![a-z])" if len(k) <= 4 else ""
        if re.search(r"(?<![a-z0-9])" + re.escape(k) + tail, t):
            return True
    return False


def classify_project(title: str, summary: str) -> dict | None:
    """Returns the radar fields, or None when the story is not about BG/SEE energy investment."""
    raw = f" {title} {summary} "
    t = raw.lower()
    bg = _has(t, BG_WORDS)
    see = sorted(c for c, ws in SEE_WORDS.items() if _has(t, ws))
    if not bg and not see:
        return None
    techs = [label for label, ws in TECH if _has(t, ws)]
    policy = _has(t, POLICY_WORDS)
    if not techs and not (policy and bg):
        return None  # outside Bulgaria only concrete technology stories count
    mw, mwh = extract_capacity(raw)
    money, cur = extract_money(raw)
    stage = None
    if _has(t, ["opens"]) and _has(t, ["factory", "plant", "facility"]) and not _has(t, ["tender", "auction", "call for"]):
        stage = "Въведен в експлоатация"
    for label, ws in ([] if stage else STAGES):
        if _has(t, ws):
            stage = label
            break
    kind = "проект" if (techs and (mw or mwh or money or stage not in (None, "Обявен"))) else (
        "пазар и регулация" if policy else "проект")
    # Relevance to the owner's goal: BESS / PV investment in Bulgaria at management level.
    score = 0
    score += 40 if bg else 15
    if "BESS" in techs:
        score += 25
    elif "PV" in techs or "ПАВЕЦ" in techs:
        score += 15
    elif techs:
        score += 8
    if mw or mwh:
        score += 10
    if money:
        score += 10
    if stage in ("Финансиране / FID", "Строителство", "Въведен в експлоатация", "Сделка (M&A)", "Договор / доставка"):
        score += 10
    if policy and bg:
        score += 5
    return {
        "country": "България" if bg else see[0],
        "countries": (["България"] if bg else []) + see,
        "tech": techs[:3] or ["Пазар"],
        "stage": stage or "Не е определен",
        "kind": kind,
        "mw": mw, "mwh": mwh,
        "money_m": money, "currency": cur,
        "score": min(score, 100),
        "extracted_by": "автоматично (правила върху заглавие и резюме)",
    }


def radar_items(raw_items: list[dict], prev: list[dict], now: dt.datetime, keep_days: int = 180) -> list[dict]:
    """raw_items: dicts with title, summary, link, source, published (ISO). Merges with the previous run."""
    out = {it["id"]: it for it in prev}
    for it in raw_items:
        c = classify_project(it.get("title", ""), it.get("summary", ""))
        if not c:
            continue
        norm = re.sub(r"[^a-z0-9]", "", it["title"].lower())[:80]
        key = hashlib.sha1(norm.encode()).hexdigest()[:12]
        if key in out:
            continue
        out[key] = {"id": key, "title": it["title"], "summary": it.get("summary", "")[:400],
                    "link": it["link"], "source": it["source"], "published": it["published"], **c}
    cutoff = now - dt.timedelta(days=keep_days)
    items = [v for v in out.values() if _parse(v.get("published")) and _parse(v["published"]) >= cutoff]
    items.sort(key=lambda x: x["published"], reverse=True)
    return items[:300]


def radar_summary(items: list[dict], now: dt.datetime) -> dict:
    """Aggregates for the radar header: what was reported in the last 90 days, by technology and stage."""
    recent = [i for i in items if _parse(i["published"]) and _parse(i["published"]) >= now - dt.timedelta(days=90)]
    bg = [i for i in recent if i["country"] == "България"]
    by_tech: dict[str, dict] = {}
    for i in bg:
        tk = i["tech"][0]
        d = by_tech.setdefault(tk, {"count": 0, "mw": 0.0, "mwh": 0.0})
        d["count"] += 1
        d["mw"] += i["mw"] or 0
        d["mwh"] += i["mwh"] or 0
    by_stage: dict[str, int] = {}
    for i in bg:
        by_stage[i["stage"]] = by_stage.get(i["stage"], 0) + 1
    return {
        "window_days": 90,
        "items_total": len(recent),
        "items_bg": len(bg),
        "bg_by_tech": by_tech,
        "bg_by_stage": by_stage,
        "note": "Сумите са по споменатите в новините мощности; един проект може да се появи в няколко статии.",
    }


# ---------------------------------------------------------------- Forum Radar

GOAL_TOPICS = {"BESS": 30, "инвестиции": 15, "финансиране": 15, "ВЕИ": 10, "PV": 10, "PPA": 8, "мрежи": 6,
               "Югоизточна Европа": 8, "регионален пазар": 6, "хибридизация": 6, "приходи": 8}


def forum_score(ev: dict) -> int:
    s = sum(GOAL_TOPICS.get(t, 2) for t in ev.get("topics", []))
    if ev.get("country") == "България":
        s += 20
    elif ev.get("region") in ("Югоизточна Европа", "Централна и Източна Европа"):
        s += 10
    return min(s, 100)


def forums(events: list[dict], prev: dict | None, now: dt.datetime, check=None) -> dict:
    """Adds days_left / phase / score; checks each event URL at most once a day (check(url) -> bool)."""
    today = now.astimezone(SOFIA).date()
    prev_checks = {e["id"]: e.get("link") for e in (prev or {}).get("events", [])}
    out = []
    for ev in events:
        e = dict(ev)
        start = _date(e.get("start"))
        end = _date(e.get("end")) or start
        if start is None:
            e["phase"] = "очаква дата"
            e["days_left"] = None
        elif end < today:
            e["phase"] = "минало"
            e["days_left"] = (start - today).days
        elif start <= today <= end:
            e["phase"] = "тече"
            e["days_left"] = 0
        else:
            e["phase"] = "предстои"
            e["days_left"] = (start - today).days
        e["score"] = forum_score(e)
        link = prev_checks.get(e["id"])
        stale = not link or link.get("checked", "")[:10] != today.isoformat()
        if check and stale:
            ok = False
            try:
                ok = bool(check(e["url"]))
            except Exception:
                ok = False
            link = {"ok": ok, "checked": now.strftime("%Y-%m-%dT%H:%MZ")}
        e["link"] = link
        out.append(e)
    order = {"тече": 0, "предстои": 1, "очаква дата": 2, "минало": 3}
    out.sort(key=lambda e: (order[e["phase"]], e["days_left"] if e["days_left"] is not None else 10**6, -e["score"]))
    return {"events": out}


# ---------------------------------------------------------------- BESS Lab indicators

def _sofia_days(hours: list) -> dict[str, list[float]]:
    days: dict[str, list[float]] = {}
    for t, v in hours:
        if v is None:
            continue
        d = _parse(t).astimezone(SOFIA).strftime("%Y-%m-%d")
        days.setdefault(d, []).append(float(v))
    return days


def daily_spread(prices: list[float], hours: int) -> float | None:
    """Mean of the `hours` most expensive minus mean of the `hours` cheapest hours of one day.
    An upper bound for one cycle (ignores charge-before-discharge order and efficiency)."""
    if len(prices) < 2 * hours:
        return None
    s = sorted(prices)
    return mean(s[-hours:]) - mean(s[:hours])


def ordered_cycle_value(prices: list[float], hours: int, eff: float) -> float:
    """Best single cycle per MW with charging strictly before discharging, `hours` each, round-trip
    efficiency eff (EUR per MW of power for that day). Exhaustive over contiguous blocks."""
    n = len(prices)
    if n < 2 * hours:
        return 0.0
    blocks = [sum(prices[i:i + hours]) for i in range(n - hours + 1)]
    best = 0.0
    min_charge = float("inf")
    for j in range(hours, n - hours + 1):
        min_charge = min(min_charge, blocks[j - hours])
        best = max(best, blocks[j] * eff - min_charge)
    return best


def lab(year: dict | None, now: dt.datetime, eff: float = 0.88) -> dict | None:
    if not year or not year.get("hours"):
        return None
    days = _sofia_days(year["hours"])
    keys = sorted(k for k, v in days.items() if len(v) >= 23)
    if len(keys) < 30:
        return None
    durations = [1, 2, 4]
    spreads = {h: [daily_spread(days[k], h) for k in keys] for h in durations}
    cycle2 = [ordered_cycle_value(days[k], 2, eff) for k in keys]
    cycle4 = [ordered_cycle_value(days[k], 4, eff) for k in keys]

    def pct(vals, p):
        v = sorted(x for x in vals if x is not None)
        if not v:
            return None
        i = min(len(v) - 1, max(0, round(p / 100 * (len(v) - 1))))
        return round(v[i], 2)

    months: dict[str, dict] = {}
    for idx, k in enumerate(keys):
        m = months.setdefault(k[:7], {"days": 0, "avg": [], "s2": [], "neg": 0, "zero_or_neg": 0, "c2": 0.0})
        p = days[k]
        m["days"] += 1
        m["avg"].append(mean(p))
        if spreads[2][idx] is not None:
            m["s2"].append(spreads[2][idx])
        m["neg"] += sum(1 for x in p if x < 0)
        m["zero_or_neg"] += sum(1 for x in p if x <= 0)
        m["c2"] += cycle2[idx]
    monthly = [{"month": mk, "days": v["days"], "avg_price": round(mean(v["avg"]), 2),
                "spread_2h_avg": round(mean(v["s2"]), 2) if v["s2"] else None,
                "negative_hours": v["neg"], "zero_or_negative_hours": v["zero_or_neg"],
                "cycle_2h_eur_per_mw": round(v["c2"], 0)} for mk, v in sorted(months.items())]
    last30 = keys[-30:]
    out = {
        "source": year.get("source"), "source_url": year.get("source_url"), "retrieved_at": year.get("retrieved_at"),
        "period": {"from": keys[0], "to": keys[-1], "days": len(keys)},
        "assumptions": {"round_trip_efficiency": eff, "cycles_per_day": 1,
                        "method": "Почасови цени ден напред (средни от 15-мин. интервали). Спред = средно от N-те най-скъпи минус N-те най-евтини часа (горна граница). Цикъл = най-добро зареждане преди разреждане, непрекъснати блокове от N часа, с КПД; без такси за мрежа, деградация, балансиране и вътрешнодневен пазар."},
        "spread": {f"{h}h": {"avg": round(mean(x for x in spreads[h] if x is not None), 2),
                             "p10": pct(spreads[h], 10), "p50": pct(spreads[h], 50), "p90": pct(spreads[h], 90),
                             "last30_avg": round(mean(x for x in spreads[h][-30:] if x is not None), 2)}
                   for h in durations},
        "cycle_value": {
            "2h": {"eur_per_mw_year": round(sum(cycle2) * 365 / len(keys), 0),
                   "eur_per_mw_last30": round(sum(cycle2[-30:]), 0),
                   "median_day": round(median(cycle2), 2)},
            "4h": {"eur_per_mw_year": round(sum(cycle4) * 365 / len(keys), 0),
                   "eur_per_mw_last30": round(sum(cycle4[-30:]), 0),
                   "median_day": round(median(cycle4), 2)},
        },
        "negative_hours_total": sum(m["negative_hours"] for m in monthly),
        "monthly": monthly,
        "last30": {"from": last30[0], "to": last30[-1]},
        "generated_at": now.strftime("%Y-%m-%dT%H:%MZ"),
        "label": "ИНДИКАТОР от исторически цени – не е прогноза за приходи",
    }
    return out


# ---------------------------------------------------------------- helpers

def _parse(s):
    if not s:
        return None
    try:
        t = dt.datetime.fromisoformat(str(s).replace("Z", "+00:00"))
    except ValueError:
        return None
    return t if t.tzinfo else t.replace(tzinfo=UTC)


def _date(s):
    try:
        return dt.date.fromisoformat(s) if s else None
    except ValueError:
        return None


def load_forum_list(path: str = FORUMS_FILE) -> list[dict]:
    with open(path, encoding="utf-8") as f:
        return json.load(f)["events"]


def build(out_dir: str, now: dt.datetime, news_items: list[dict], fetch_module, load_prev) -> dict:
    """Called from fetch.main(). Writes radar.json, forums.json, lab.json. Never raises."""
    report = {}
    iso = lambda t: t.strftime("%Y-%m-%dT%H:%MZ")
    # Radar: general news items + the Southeast-Europe feeds.
    try:
        raw = [{"title": n["title"], "summary": n.get("summary_original", ""), "link": n["link"],
                "source": n["source"], "published": n["published"]} for n in news_items]
        cutoff = now - dt.timedelta(days=180)
        prev_radar = load_prev("radar.json") or {}
        deep = prev_radar.get("deep_scan", "")[:10] != iso(now)[:10]
        jobs = [(fid, fname, url) for fid, fname, url, _t in RADAR_FEEDS]
        if deep:
            bg_url = RADAR_FEEDS[0][2]
            jobs += [(RADAR_FEEDS[0][0], RADAR_FEEDS[0][1], f"{bg_url}?paged={n}") for n in DEEP_PAGES]
        for fid, fname, url in jobs:
            try:
                body = fetch_module.http_get(url, timeout=30, retries=1,
                                             accept="application/rss+xml, application/atom+xml, */*")
                got = fetch_module.parse_feed(body)
                fetch_module.mark("rss_" + fid, fname, url, True)
            except Exception as e:
                if "paged=" not in url:  # running past the last archive page is normal
                    fetch_module.mark("rss_" + fid, fname, url, False, str(e))
                continue
            for d in got[:60]:
                pub = fetch_module.parse_date(d.get("date", ""))
                if pub is None or pub < cutoff or pub > now + dt.timedelta(days=1):
                    continue
                raw.append({"title": d["title"], "summary": d.get("summary", ""), "link": d["link"],
                            "source": fname, "published": iso(pub)})
        items = radar_items(raw, prev_radar.get("items", []), now)
        radar = {"generated_at": iso(now), "summary": radar_summary(items, now), "items": items,
                 "deep_scan": iso(now) if deep else prev_radar.get("deep_scan"),
                 "method": "Ключови думи и регулярни изрази върху заглавието и резюмето на оригиналната статия. Стойностите не са проверени от редактор."}
        _write(out_dir, "radar.json", radar)
        report["radar"] = len(items)
    except Exception as e:
        report["radar_error"] = str(e)
    # Forums.
    try:
        def check(url):
            fetch_module.http_get(url, timeout=20, retries=0, accept="text/html,*/*")
            return True
        f = forums(load_forum_list(), load_prev("forums.json"), now, check)
        f.update({"generated_at": iso(now),
                  "note": "Ръчно проверен списък (data/forums.json); датите без потвърждение не се попълват."})
        _write(out_dir, "forums.json", f)
        report["forums"] = len(f["events"])
    except Exception as e:
        report["forums_error"] = str(e)
    # Lab: once a day is enough (prices_365 changes daily).
    try:
        prev_lab = load_prev("lab.json")
        if prev_lab and prev_lab.get("generated_at", "")[:10] == iso(now)[:10]:
            lab_out = prev_lab
        else:
            year = None
            p = os.path.join(out_dir, "prices_365.json")
            if os.path.exists(p):
                with open(p, encoding="utf-8") as fh:
                    year = json.load(fh)
            lab_out = lab(year or load_prev("prices_365.json"), now)
        if lab_out:
            _write(out_dir, "lab.json", lab_out)
            report["lab"] = lab_out["period"]["days"]
    except Exception as e:
        report["lab_error"] = str(e)
    return report


def _write(out_dir, name, obj):
    with open(os.path.join(out_dir, name), "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, separators=(",", ":"))


if __name__ == "__main__":
    # Stand-alone check run: builds the three files from the public feed of the last run.
    import sys
    sys.path.insert(0, HERE)
    import fetch  # noqa: E402
    out = os.environ.get("OUT_DIR", "out/strategy")
    os.makedirs(out, exist_ok=True)
    news = (fetch.load_prev("news.json") or {}).get("items", [])
    now = dt.datetime.now(UTC).replace(second=0, microsecond=0)
    print(json.dumps(build(out, now, news, fetch, fetch.load_prev), ensure_ascii=False))
    print(json.dumps(list(fetch.STATUS.values()), ensure_ascii=False, indent=1))
    with open(os.path.join(out, "radar.json"), encoding="utf-8") as fh:
        r = json.load(fh)
    print(json.dumps(r["summary"], ensure_ascii=False))
    for i in r["items"]:
        print(i["published"][:10], i["country"], i["tech"], i["stage"], i["mw"], i["mwh"], i["money_m"], i["currency"],
              i["score"], "|", i["title"][:100])
    with open(os.path.join(out, "forums.json"), encoding="utf-8") as fh:
        for e in json.load(fh)["events"]:
            print(e["phase"], e["days_left"], e["score"], e["link"], e["name"])
