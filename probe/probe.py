import os, sys, json, urllib.request, urllib.parse, datetime as dt, xml.etree.ElementTree as ET
os.makedirs("probe/out", exist_ok=True)
T=os.environ.get("ENTSOE_TOKEN","")
EIC="10YCA-BULGARIA-R"
def q(p):
    u="https://web-api.tp.entsoe.eu/api?"+urllib.parse.urlencode(dict(p,securityToken=T))
    try: return urllib.request.urlopen(u,timeout=90).read()
    except Exception as e:
        b=getattr(e,"read",lambda:b"")(); return b
def series(b):
    out=[]
    try: r=ET.fromstring(b)
    except Exception as e: return [{"err":str(e),"raw":b[:300].decode("utf8","ignore")}]
    L=lambda e:e.tag.split("}")[-1]
    if L(r)!="GL_MarketDocument" and "Acknowledgement" in L(r):
        return [{"ack":b[:600].decode("utf8","ignore")}]
    for ts in [e for e in r if L(e)=="TimeSeries"]:
        d={}
        for el in ts.iter():
            n=L(el)
            if n in ("mRID","name","psrType","quantity","implementation_DateAndOrTime.date","nominalP","registeredResource.mRID","registeredResource.name") and el.text:
                d.setdefault(n,[]).append(el.text.strip())
        out.append(d)
    return out
res={}
y0="202601010000"; y1="202701010000"
for proc in ["A33"]:
    for dom in ["in_Domain"]:
        b=q({"documentType":"A71","processType":proc,dom:EIC,"periodStart":"202512312300","periodEnd":"202612312300"})
        res[f"A71_{proc}"]=series(b)[:40]
b=q({"documentType":"A73","processType":"A16","in_Domain":EIC,"periodStart":"202612272300","periodEnd":"202612282300"})
res["A73"]=[{k:v[:4] for k,v in s.items() if k!="quantity"} for s in series(b)][:40]
b=q({"documentType":"A95","businessType":"B11","BiddingZone_Domain":EIC,"Implementation_DateAndOrTime":"2026-12-01"})
res["A95"]=series(b)[:5]
json.dump(res,open("probe/out/a71.json","w"),indent=1,ensure_ascii=False)
