import urllib.request, re, ssl
UA={"User-Agent":"EnergyIntelligenceBulgaria/1.0 (+https://github.com/ngerchev-code/energy-intelligence)"}
URLS=[
 "https://www.eia.gov/dnav/pet/hist/LeafHandler.ashx?n=PET&s=RBRTE&f=D",
 "https://www.eia.gov/dnav/ng/hist/rngwhhdD.htm",
 "https://thedocs.worldbank.org/en/doc/74e8be41ceb20fa0da750cda2f6b9e4e-0050012026/world-bank-commodities-price-data-the-pink-sheet",
 "https://thedocs.worldbank.org/en/doc/74e8be41ceb20fa0da750cda2f6b9e4e-0050012026/related/CMO-Historical-Data-Monthly.xlsx",
 "https://www.worldbank.org/en/research/commodity-markets",
 "https://energy.ec.europa.eu/data-and-analysis/weekly-oil-bulletin_en",
 "https://www.balkangashub.bg/en",
 "https://transparency.entsog.eu/api/v1/operationaldatas?limit=5&indicator=Physical%20Flow&periodType=day&from=2026-12-20&to=2026-12-22&countryKey=BG",
 "https://alsi.gie.eu/api?country=GR",
]
for u in URLS:
    try:
        r=urllib.request.urlopen(urllib.request.Request(u,headers=UA),timeout=40)
        b=r.read(); t=b[:200000].decode("utf-8","replace")
        print("==",r.status,len(b),r.headers.get("content-type"),u)
        for m in sorted(set(re.findall(r'href="([^"]+?\.(?:xlsx|xls|csv)[^"]*)"',t)))[:25]: print("  link",m)
        if "LeafHandler" in u or "rngwhhd" in u: print(re.sub(r"\s+"," ",re.sub("<[^>]+>"," ",t))[-1500:])
        if "entsog" in u or "alsi" in u: print(t[:1500])
        if "balkangashub" in u: print([x for x in re.findall(r'href="([^"]+)"',t) if "trad" in x.lower() or "price" in x.lower() or "result" in x.lower()][:30])
    except Exception as e: print("== ERR",u,e)
