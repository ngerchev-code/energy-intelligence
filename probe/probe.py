import sys, json, datetime as dt, os
sys.path.insert(0,"pipeline"); import commodities, ships
now=dt.datetime.now(dt.timezone.utc).replace(second=0,microsecond=0)
out=commodities.build(None, now)
os.makedirs("probe/out",exist_ok=True)
json.dump(out, open("probe/out/commodities.json","w"), ensure_ascii=False, separators=(",",":"))
print("errors", out["errors"]); print({k: len(json.dumps(v)) for k,v in out["sections"].items()})
print(json.dumps(ships.build(None, now, "")["status"]))
