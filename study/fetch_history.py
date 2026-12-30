"""Downloads FMI observations for the six study days into study/web/data."""
import datetime as dt
import json
import math
import time
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

# Observation stations closest to the study route (Helsinki - Vantaa).
STATIONS = [
    {"id": 101004, "name": "Helsinki Kumpula", "lat": 60.2031, "lon": 24.9613},
    {"id": 100968, "name": "Helsinki-Vantaa airport", "lat": 60.3267, "lon": 24.9567},
]
PARAMETERS = {"t2m": "temp", "ws_10min": "wind", "wd_10min": "dir", "r_1h": "rain"}
WML = "{http://www.opengis.net/waterml/2.0}"
GML_ID = "{http://www.opengis.net/gml/3.2}id"


def fetch(url):
    for attempt in range(3):
        try:
            with urllib.request.urlopen(url, timeout=60) as response:
                return response.read()
        except OSError:
            if attempt == 2:
                raise
            time.sleep(5)


def observations(station, day):
    # Helsinki is UTC+2 or +3, so this covers the whole local day with a margin.
    start = dt.datetime.combine(day, dt.time()) - dt.timedelta(hours=6)
    end = start + dt.timedelta(hours=32)
    url = (
        "https://opendata.fmi.fi/wfs?service=WFS&version=2.0.0&request=getFeature"
        "&storedquery_id=fmi::observations::weather::timevaluepair"
        f"&fmisid={station}&parameters={','.join(PARAMETERS)}"
        f"&starttime={start:%Y-%m-%dT%H:%M:%SZ}&endtime={end:%Y-%m-%dT%H:%M:%SZ}&timestep=60"
    )
    series = {name: [] for name in PARAMETERS.values()}
    for ts in ET.fromstring(fetch(url)).iter(WML + "MeasurementTimeseries"):
        name = PARAMETERS[ts.get(GML_ID).rsplit("-", 1)[-1]]
        for point in ts.iter(WML + "MeasurementTVP"):
            at = dt.datetime.fromisoformat(point.find(WML + "time").text.replace("Z", "+00:00"))
            value = float(point.find(WML + "value").text)
            if not math.isnan(value):
                series[name].append([int(at.timestamp()), value])
    return series


# Six weekdays of 2026 chosen to differ from each other as much as possible.
STUDY_DAYS = [
    "2026-01-05",  # hard frost, dry, dark
    "2026-07-31",  # warm, heavy showers at some departure times on the way home
    "2026-08-03",  # warm and dry
    "2026-10-06",  # mild, dry, very windy
    "2026-11-02",  # cool, light rain
    "2026-12-11",  # just below zero, wet and windy, dark
]

days = {}
for date in STUDY_DAYS:
    days[date] = [observations(s["id"], dt.date.fromisoformat(date)) for s in STATIONS]
    print(date, [{k: len(v) for k, v in s.items()} for s in days[date]])

# Every morning and afternoon must be covered by at least one station for every quantity.
for date, stations in days.items():
    for name in PARAMETERS.values():
        have = {t for s in stations for t, _ in s[name]}
        base = int(dt.datetime.fromisoformat(date + "T00:00:00+00:00").timestamp())
        missing = [h for h in range(3, 17) if base + h * 3600 not in have]
        if missing:
            print(f"WARNING {date} {name}: no observation at UTC hours {missing}")

out = Path(__file__).parent / "web" / "data" / "weather.js"
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(
    "// FMI open data (observations), CC BY 4.0. Written by study/fetch_history.py.\n"
    "window.HISTORY = " + json.dumps({"stations": STATIONS, "days": days}, separators=(",", ":")) + ";\n"
)
