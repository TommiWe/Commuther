import datetime as dt, json
exec(open("study/fetch_history.py").read().split("days = {}")[0].replace("Path(__file__)", "Path('study')"))
def span(station, start, end):
    url = ("https://opendata.fmi.fi/wfs?service=WFS&version=2.0.0&request=getFeature"
           "&storedquery_id=fmi::observations::weather::timevaluepair"
           f"&fmisid={station}&parameters={','.join(PARAMETERS)}"
           f"&starttime={start:%Y-%m-%dT%H:%M:%SZ}&endtime={end:%Y-%m-%dT%H:%M:%SZ}&timestep=60")
    series = {n: [] for n in PARAMETERS.values()}
    for ts in ET.fromstring(fetch(url)).iter(WML + "MeasurementTimeseries"):
        name = PARAMETERS[ts.get(GML_ID).rsplit("-", 1)[-1]]
        for p in ts.iter(WML + "MeasurementTVP"):
            at = dt.datetime.fromisoformat(p.find(WML + "time").text.replace("Z", "+00:00"))
            v = float(p.find(WML + "value").text)
            if not math.isnan(v):
                series[name].append([int(at.timestamp()), v])
    return series
year = []
for s in STATIONS:
    total = {n: {} for n in PARAMETERS.values()}
    start = dt.datetime(2026, 1, 1)
    while start < dt.datetime(2026, 12, 30):
        end = min(start + dt.timedelta(days=20), dt.datetime(2026, 12, 30))
        for n, rows in span(s["id"], start, end).items():
            total[n].update(dict(rows))
        start = end
    year.append({n: sorted(v.items()) for n, v in total.items()})
    print(s["name"], {n: len(v) for n, v in year[-1].items()})
Path("year.json").write_text(json.dumps(year, separators=(",", ":")))
