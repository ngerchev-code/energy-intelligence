import urllib.request, re, os, json
os.makedirs("probe/out", exist_ok=True)
H={"User-Agent":"Mozilla/5.0 (EnergyIntelligenceBG data probe)"}
def get(u):
    try:
        r=urllib.request.urlopen(urllib.request.Request(u,headers=H),timeout=40); return r.status,r.read()
    except Exception as e: return str(e),b""
log=[]
B="https://www.eex.com/fileadmin/EEX/Downloads/Markets/Environmentals/EUA_Emission_Spot_Primary_Market_Auction_Report/"
for u in [B+"emission-spot-primary-market-auction-report-2026-data.xlsx",
          B+"Archive_Reports/emission-spot-primary-market-auction-report-2026-data.xlsx",
          "https://www.eex.com/fileadmin/EEX/Downloads/EUA_Emission_Spot_Primary_Market_Auction_Report/emission-spot-primary-market-auction-report-2026-data.xlsx",
          "https://public.eex-group.com/eex/eua-auction-report/emission-spot-primary-market-auction-report-2026-data.xlsx"]:
    s,b=get(u); log.append({"u":u,"s":s,"n":len(b)})
    if b: open("probe/out/rep2026.xlsx","wb").write(b)
s,b=get("https://www.eex.com/en/market-data/environmentals/eu-ets-auctions"); t=b.decode("utf8","ignore")
log.append({"hits":sorted(set(re.findall(r'[\w/\.\-:]*auction-report[\w/\.\-]*',t)))[:40],
            "xhr":sorted(set(re.findall(r'https?://[\w\.\-]+eex[\w\.\-/]*api[\w\.\-/?=&]*',t)))[:40]})
json.dump(log,open("probe/out/log.json","w"),indent=1)
