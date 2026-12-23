import urllib.error
import urllib.request, http.cookiejar, re, os, urllib.parse, json
UA="EnergyIntelligenceBulgaria/1.0 (+https://github.com/ngerchev-code/energy-intelligence)"
cj=http.cookiejar.CookieJar(); op=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))
def get(u,data=None,h=None):
    r=urllib.request.Request(u,data=data,headers={"User-Agent":UA,**(h or {})}); return op.open(r,timeout=60).read()
os.makedirs("probe/out",exist_ok=True)
home=get("https://www.balkangashub.bg/en").decode()
tok=re.search(r'csrf-token" content="([^"]+)"',home).group(1)
js=re.search(r'src="(/js/app\.js[^"]*)"',home).group(1)
open("probe/out/bgh_app.js","wb").write(get("https://www.balkangashub.bg"+js))
for p in []:
    try: open("probe/out/bgh"+p.replace("/","_")+".html","wb").write(get("https://www.balkangashub.bg"+p)); print("ok",p)
    except Exception as e: print("ERR",p,e)
for body in [{"date_from":"2026-11-23","date_to":"2026-12-23","type":"DA","currency":"EUR","year":""},{"date_from":"2026-11-23","date_to":"2026-12-23","type":"WD","currency":"EUR","year":""}]:
    try:
        b=get("https://www.balkangashub.bg/ajax/spotMarketData",urllib.parse.urlencode(body).encode(),
              {"X-CSRF-TOKEN":tok,"X-Requested-With":"XMLHttpRequest","Referer":"https://www.balkangashub.bg/en"})
        print(body, b[:3000]); open('probe/out/bgh_spot.json','wb').write(b); 
    except urllib.error.HTTPError as e: print("ERR",body,e,e.read()[:800])
