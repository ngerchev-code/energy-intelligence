import urllib.request, re, os, json
os.makedirs("probe/out", exist_ok=True)
H={"User-Agent":"Mozilla/5.0 (EnergyIntelligenceBG data probe)"}
def get(u):
    try:
        r=urllib.request.urlopen(urllib.request.Request(u,headers=H),timeout=40); b=r.read(); return r.status,b
    except Exception as e: return str(e),b""
log=[]
for u in ["https://www.eex.com/en/market-data/environmentals/eu-ets-auctions",
          "https://www.eex.com/en/markets/environmentals/eu-ets1-eu-ets2-auctions/eu-ets1-auctions",
          "https://www.eex.com/en/market-data/market-data-hub/environmentals-data"]:
    s,b=get(u); t=b.decode("utf8","ignore")
    links=sorted(set(re.findall(r'href="([^"]+\.(?:xlsx|xls|csv|zip))"',t)))
    log.append({"u":u,"s":s,"n":len(b),"links":links})
for l in list(log):
    for x in l.get("links",[]):
        if "uction" in x and ("2026" in x or "2025" in x):
            u = x if x.startswith("http") else "https://www.eex.com"+x
            s,b=get(u); log.append({"dl":u,"s":s,"n":len(b)})
            if b: open("probe/out/"+u.split("/")[-1],"wb").write(b)
# also ember carbon price
for u in ["https://ember-energy.org/data/carbon-price-viewer/","https://api.ember-energy.org/v1/carbon-price?"]:
    s,b=get(u); log.append({"u":u,"s":s,"n":len(b),"head":b[:300].decode("utf8","ignore")})
json.dump(log,open("probe/out/log.json","w"),indent=1)
