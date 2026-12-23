import urllib.request, os
UA={"User-Agent":"EnergyIntelligenceBulgaria/1.0 (+https://github.com/ngerchev-code/energy-intelligence)"}
E="https://www.eia.gov/dnav/pet/hist/LeafHandler.ashx?n=PET&f=D&s="
F={
 "eia_brent.html":E+"RBRTE","eia_wti.html":E+"RWTC","eia_gasoline.html":E+"EER_EPMRU_PF4_Y35NY_DPG",
 "eia_ulsd.html":E+"EER_EPD2DXL0_PF4_Y35NY_DPG","eia_jet.html":E+"EER_EPJK_PF4_RGC_DPG",
 "eia_propane.html":E+"EER_EPLLPA_PF4_Y44MB_DPG","eia_hh.html":"https://www.eia.gov/dnav/ng/hist/rngwhhdD.htm",
 "wb_monthly.xlsx":"https://thedocs.worldbank.org/en/doc/74e8be41ceb20fa0da750cda2f6b9e4e-0050012026/related/CMO-Historical-Data-Monthly.xlsx",
 "ec_withtax.xlsx":"https://energy.ec.europa.eu/document/download/264c2d0f-f161-4ea3-a777-78faae59bea0_en?filename=Weekly%20Oil%20Bulletin%20Weekly%20prices%20with%20Taxes%20-%202026-09-21.xlsx",
 "ec_history.xlsx":"https://energy.ec.europa.eu/document/download/906e60ca-8b6a-44e7-8589-652854d2fd3f_en?filename=Weekly_Oil_Bulletin_Prices_History_maticni_4web.xlsx",
 "bgh_home.html":"https://www.balkangashub.bg/en",
 "bgh_igb.html":"https://www.balkangashub.bg/en/products/trading-point-igb-locational",
 "bgh_market.html":"https://www.balkangashub.bg/en/market-data",
 "bgh_results.html":"https://www.balkangashub.bg/en/trading-results",
 "ibex_dam.html":"https://ibex.bg/dam-history/",
 "ibex_home.html":"https://ibex.bg/en/",
 "entsog_bg.json":"https://transparency.entsog.eu/api/v1/operationaldatas?limit=500&indicator=Physical%20Flow&periodType=day&from=2026-12-15&to=2026-12-22&countryKey=BG",
}
os.makedirs("probe/out",exist_ok=True)
for n,u in F.items():
    try:
        b=urllib.request.urlopen(urllib.request.Request(u,headers=UA),timeout=60).read()
        open("probe/out/"+n,"wb").write(b); print("ok",n,len(b))
    except Exception as e: print("ERR",n,e)
