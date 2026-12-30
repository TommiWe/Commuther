(function () {
  "use strict";
  const xml = new DOMParser().parseFromString(window.ROUTE_GPX, "application/xml");
  const raw = [...xml.getElementsByTagNameNS("*", "trkpt")];
  const route = Core.thin(raw.map(p => ({ lat: +p.getAttribute("lat"), lon: +p.getAttribute("lon") })));
  const duration = Math.floor((Date.parse(raw[raw.length - 1].textContent) - Date.parse(raw[0].textContent)) / 60000);
  const windows = [
    { title: "Morning, leaving 6:00–8:00", points: route, start: 360, end: 480 },
    { title: "Return, leaving 15:00–17:00", points: [...route].reverse(), start: 900, end: 1020 },
  ];
  const dates = Object.keys(window.HISTORY.days).sort();
  const range = (rides, f, digits) => {
    const v = rides.filter(Boolean).map(f);
    if (!v.length) return "–";
    const fix = x => x.toFixed(digits).replace(/^-(?=0(\.0+)?$)/, "");
    const lo = fix(Math.min(...v)), hi = fix(Math.max(...v));
    return lo === hi ? lo : `${lo} … ${hi}`;
  };
  const results = windows.map(w => dates.map(date => {
    const times = [];
    for (let m = w.start; m <= w.end; m += 10) times.push(Core.toEpoch(date, m));
    const fractions = Core.sampleFractions(w.points);
    const rides = Core.rideWeather(w.points, duration, times, fractions,
      fractions.map(f => Core.historyAt(window.HISTORY, date, Core.pointAt(w.points, f))));
    const best = Core.optimalWindow(rides);
    return { date, times, rides, best: best ? [...new Set([clock(times[best[0]]), clock(times[best[1]])])].join("–") : "–" };
  }));
  const content = document.getElementById("content");
  content.append(h("p", {}, `Route ${(Core.routeLengthM(route) / 1000).toFixed(1)} km, ${duration} min.`));
  windows.forEach((w, i) => content.append(h("h2", {}, w.title), h("div", { class: "scroll" }, h("table", {},
    h("tr", {}, ["Date", "Temperature °C", "Rain mm", "Wind m/s", "Tailwind m/s", "Daylight %", "Optimal window"].map(x => h("th", {}, x))),
    results[i].map(d => h("tr", {}, [d.date,
      range(d.rides.flatMap(r => r ? [{ t: r.minTemp }, { t: r.maxTemp }] : []), x => x.t, 0),
      range(d.rides, r => r.rainMm, 1), range(d.rides, r => r.windSpeed, 0), range(d.rides, r => r.tailwind, 1),
      range(d.rides, r => r.daylight, 0), d.best].map(x => h("td", {}, x))))))));
  dates.forEach((date, k) => content.append(h("h2", {}, date), windows.map((w, i) => h("div", {},
    h("h3", {}, w.title), h("div", { class: "charts" }, rideCharts(results[i][k].times.map(clock), results[i][k].rides))))));
})();
