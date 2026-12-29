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
b=q({"documentType":"A95","businessType":"B11","BiddingZone_Domain":EIC,"Implementation_DateAndOrTime":"2026-12-01"})
open("probe/out/a95.xml","wb").write(b)
json.dump({"n":len(b)},open("probe/out/a71.json","w"))
