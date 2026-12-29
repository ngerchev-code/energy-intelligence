import urllib.request, urllib.parse, json, os, collections
UA="EnergyIntelligenceBulgaria/1.0 (+https://github.com/ngerchev-code/energy-intelligence)"
Q='''[out:json][timeout:180];
area["ISO3166-1"="BG"][admin_level=2]->.bg;
(nwr["power"="plant"](area.bg);
 node["power"="generator"]["generator:source"="wind"](area.bg);
 nwr["power"="generator"]["generator:source"="battery"](area.bg);
 nwr["man_made"="storage_tank"]["content"="gas"](area.bg);
 nwr["industrial"="refinery"](area.bg);
 nwr["industrial"="oil_refinery"](area.bg);
 nwr["man_made"="petroleum_well"](area.bg);
);
out center tags;'''
os.makedirs("probe/out",exist_ok=True)
for url in ["https://overpass-api.de/api/interpreter","https://overpass.kumi.systems/api/interpreter"]:
    try:
        b=urllib.request.urlopen(urllib.request.Request(url,data=urllib.parse.urlencode({"data":Q}).encode(),headers={"User-Agent":UA}),timeout=240).read()
        d=json.loads(b); el=d["elements"]; print("ok",url,len(el),len(b))
        open("probe/out/osm.json","wb").write(b)
        c=collections.Counter((e["tags"].get("power"),e["tags"].get("plant:source") or e["tags"].get("generator:source") or e["tags"].get("industrial") or e["tags"].get("man_made")) for e in el)
        for k,v in c.most_common(40): print(k,v)
        break
    except Exception as e: print("ERR",url,e)
