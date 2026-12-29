import urllib.request, urllib.parse, json, os, collections
UA="EnergyIntelligenceBulgaria/1.0 (+https://github.com/ngerchev-code/energy-intelligence)"
Q='''[out:json][timeout:180];
area["ISO3166-1"="BG"][admin_level=2]->.bg;
(way["man_made"="pipeline"]["substance"~"gas"](area.bg);
 way["man_made"="pipeline"]["substance"~"oil"](area.bg);
 nwr["industrial"="gas_storage"](area.bg);
 nwr["name"~"Чирен|Нефтохим|Лукойл|Neftochim|Lukoil|компресорна|Компресорна|ГИС|Росенец",i](area.bg);
 nwr["pipeline"="substation"](area.bg);
);
out geom tags qt;'''
os.makedirs("probe/out",exist_ok=True)
b=urllib.request.urlopen(urllib.request.Request("https://overpass-api.de/api/interpreter",data=urllib.parse.urlencode({"data":Q}).encode(),headers={"User-Agent":UA}),timeout=240).read()
d=json.loads(b)["elements"]; print("ok",len(d),len(b))
open("probe/out/gas.json","wb").write(b)
c=collections.Counter((e["type"],e["tags"].get("man_made"),e["tags"].get("substance"),e["tags"].get("industrial"),e["tags"].get("pipeline")) for e in d)
for k,v in c.most_common(20): print(k,v)
names=collections.Counter(e["tags"].get("name") or e["tags"].get("operator") for e in d if e["type"]=="way" and e["tags"].get("man_made")=="pipeline")
print(names.most_common(25))
for e in d:
    if e["tags"].get("man_made")!="pipeline": print(e["type"],e["tags"].get("name"),e["tags"].get("industrial") or e["tags"].get("pipeline") or e["tags"].get("landuse"),e.get("bounds") or (e.get("lat"),e.get("lon")))
