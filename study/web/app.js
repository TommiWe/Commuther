/* The Commuther app as a web page. createApp() keeps the same screens and behaviour as the Android app. */
function createApp(root, options) {
  "use strict";
  // options: clock() -> epoch seconds, history (date string or null), gpx {name, text}, onChange()
  const state = { commutes: options.commutes || [], currentId: null, stack: [{ name: "main" }], selected: {} };
  state.currentId = state.commutes[0]?.id || null;
  const outlooks = {}, cache = {};
  let map = null;
  const commute = id => state.commutes.find(c => c.id === id);
  const screen = () => state.stack[state.stack.length - 1];
  const newId = () => Math.random().toString(36).slice(2, 10);
  const changed = () => options.onChange(state.commutes);

  function open(s) { state.stack.push(s); render(); }
  function back() { if (state.stack.length > 1) state.stack.pop(); render(); }
  function home() { state.stack = [{ name: "main" }]; render(); }

  /* Links two commutes both ways and releases earlier partners; a null other unpairs. */
  function pair(id, other) {
    if (id === other) return;
    for (const c of state.commutes) {
      if (c.id === id) c.pairedId = other;
      else if (c.id === other) c.pairedId = id;
      else if (c.pairedId === id || (other && c.pairedId === other)) c.pairedId = null;
    }
    changed();
  }
  function makeCommute(fields) {
    return Object.assign({ id: newId(), recurring: true, days: [1, 2, 3, 4, 5], windowStart: 420, windowEnd: 540, dates: [], pairedId: null }, fields);
  }
  function add(c, pairWith) {
    state.commutes.push(c);
    if (pairWith) pair(c.id, pairWith);
    changed();
    state.currentId = c.id;
    state.stack = [{ name: "main" }, { name: "options", id: c.id }];
    render();
  }
  function update(id, fields) {
    Object.assign(commute(id), fields);
    delete outlooks[id];
    changed();
    render();
  }
  function remove(id) {
    pair(id, null);
    state.commutes = state.commutes.filter(c => c.id !== id);
    delete outlooks[id];
    if (state.currentId === id) state.currentId = state.commutes[0]?.id || null;
    changed();
    home();
  }

  async function fetchText(url) {
    const response = await fetch(url);
    if (!response.ok) throw new Error(`${new URL(url).host} answered ${response.status}`);
    return response;
  }
  async function forecast(point, from, to) {
    if (options.history) return Core.historyAt(window.HISTORY, options.history, point);
    const iso = t => new Date(t * 1000).toISOString().slice(0, 19) + "Z";
    const url = "https://opendata.fmi.fi/wfs?service=WFS&version=2.0.0&request=getFeature" +
      "&storedquery_id=fmi::forecast::harmonie::surface::point::timevaluepair" +
      `&latlon=${point.lat.toFixed(4)},${point.lon.toFixed(4)}&parameters=Temperature,Precipitation1h,WindSpeedMS,WindDirection` +
      `&starttime=${iso(Math.floor(from / 3600) * 3600)}&endtime=${iso(Math.floor(to / 3600) * 3600 + 3600)}&timestep=60`;
    if (cache[url] && Date.now() - cache[url].at < 15 * 60000) return cache[url].value;
    const xml = new DOMParser().parseFromString(await (await fetchText(url)).text(), "application/xml");
    const value = { temp: [], rain: [], wind: [], dir: [] };
    const names = { Temperature: "temp", Precipitation1h: "rain", WindSpeedMS: "wind", WindDirection: "dir" };
    for (const series of xml.getElementsByTagNameNS("*", "MeasurementTimeseries")) {
      const name = names[(series.getAttribute("gml:id") || "").split("-").pop()];
      for (const p of series.getElementsByTagNameNS("*", "MeasurementTVP")) {
        const t = Date.parse(p.getElementsByTagNameNS("*", "time")[0].textContent) / 1000;
        const v = parseFloat(p.getElementsByTagNameNS("*", "value")[0].textContent);
        if (name && !Number.isNaN(v)) value[name].push([t, v]);
      }
    }
    cache[url] = { at: Date.now(), value };
    return value;
  }

  async function refresh(id) {
    const c = commute(id), now = options.clock();
    if (!c) return;
    const win = Core.nextWindow(c, now);
    if (!win) { outlooks[id] = { window: null }; paintMain(); return; }
    const times = Core.departures(win, now);
    const key = JSON.stringify([win, times, c.durationMin, c.points.length]);
    if (outlooks[id]?.key !== key) state.selected[id] = 0;
    const outlook = outlooks[id] = { key, window: win, departures: times, rides: times.map(() => null), loading: true };
    try {
      const from = Core.toEpoch(win.date, win.start), to = Core.toEpoch(win.date, win.end) + c.durationMin * 60;
      const fractions = Core.sampleFractions(c.points);
      const forecasts = await Promise.all(fractions.map(f => forecast(Core.pointAt(c.points, f), from, to)));
      outlook.rides = Core.rideWeather(c.points, c.durationMin, times, fractions, forecasts);
      outlook.best = Core.optimalWindow(outlook.rides);
      outlook.tooEarly = from - now >= 6 * 3600;
    } catch (e) {
      outlook.error = e.message || "Could not get the forecast";
    }
    outlook.loading = false;
    if (outlooks[id] === outlook) paintMain();
  }

  /* ---------- dialogs ---------- */
  function dialog(title, body, buttons) {
    const close = () => back.remove();
    const back = h("div", { class: "scrim", onclick: e => { if (e.target === back) close(); } },
      h("div", { class: "dialog", role: "dialog" }, h("h2", {}, title), body,
        h("div", { class: "actions" }, buttons.map(([label, run]) =>
          h("button", { class: "text", onclick: () => { if (!run || run() !== false) close(); } }, label)))));
    root.append(back);
    return close;
  }
  function choose(title, items, pick) {
    let close;
    close = dialog(title, h("div", { class: "scroll" }, items.map((label, i) =>
      h("button", { class: "choice", onclick: () => { close(); pick(i); } }, label))), [["Cancel"]]);
  }
  function askText(title, initial, numeric, done) {
    const input = h("input", { value: initial, inputmode: numeric ? "numeric" : "text" });
    dialog(title, input, [["Cancel"], ["OK", () => done(input.value.trim())]]);
  }
  function askTime(title, initial, done) {
    const select = (count, value, label) => h("select", { "aria-label": label },
      Array.from({ length: count }, (_, i) => h("option", { value: i, selected: i === value }, String(i).padStart(2, "0"))));
    const hour = select(24, Math.floor(initial / 60), "Hours"), minute = select(60, initial % 60, "Minutes");
    dialog(title, h("div", { class: "timepick" }, hour, ":", minute),
      [["Cancel"], ["OK", () => { setTimeout(() => done(+hour.value * 60 + +minute.value)); }]]);
  }
  function askWindow(start, end, done) {
    askTime("Earliest departure", start, from => askTime("Latest departure", Math.max(end, from),
      to => done(from, to >= from ? to : Math.min(from + 60, 1439))));
  }

  /* ---------- screens ---------- */
  const button = (label, onclick, cls = "tonal") => h("button", { class: cls, onclick }, label);
  const wide = (label, onclick) => button(label, onclick, "tonal wide");
  const page = (title, ...children) => h("div", { class: "page" }, h("h1", {}, title), h("hr"), ...children);

  function newMap(el) {
    map = L.map(el, { zoomControl: false, attributionControl: true }).setView([60.1845, 24.89], 12);
    map.attributionControl.setPrefix(false);
    L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", { maxZoom: 19, attribution: "© OpenStreetMap contributors" }).addTo(map);
    return map;
  }
  function drawRoute(m, points, headroom) {
    const line = L.polyline(points.map(p => [p.lat, p.lon]), { color: "#3a00d2", weight: 4, interactive: false }).addTo(m);
    m.fitBounds(line.getBounds(), { paddingTopLeft: [20, headroom], paddingBottomRight: [20, 20], animate: false });
    return line;
  }

  let panel = null;
  function paintMain() {
    if (screen().name === "graphs") return render();
    if (screen().name !== "main" || !panel) return;
    const c = commute(state.currentId), o = c && outlooks[c.id];
    const pages = state.commutes.filter(x => x.id === c.id || x.id === c.pairedId);
    const body = h("div", { class: "weather" });
    if (o && !o.window) {
      body.append(h("h2", {}, c.name), h("p", { class: "big" }, "No upcoming commute. Add days or dates in Route options."));
    } else if (o) {
      const times = o.departures;
      let index = Math.min(state.selected[c.id] || 0, times.length - 1);
      const day = new Date(o.window.date + "T12:00:00Z");
      const weekday = day.toLocaleDateString("en-GB", { weekday: "short", timeZone: "UTC" });
      body.append(h("div", { class: "sub" }, `${c.name} · ${weekday} ${day.getUTCDate()}.${day.getUTCMonth() + 1}.`),
        h("div", { class: "title" }, "Time of departure"));
      const chosen = h("span", { class: "chosen" }, clock(times[index]));
      const rows = h("div", { class: "rows" });
      const paintRows = () => {
        rows.replaceChildren();
        const ride = o.rides[index];
        if (o.error) rows.append(h("p", { class: "error" }, o.error), button("Try again", () => { refresh(c.id); }, "filled"));
        else if (ride) weatherRows(rows, ride);
        else if (o.loading) rows.append(h("div", { class: "spinner", "aria-label": "Loading" }));
        else rows.append(h("p", { class: "big" }, "FMI has no forecast for this time yet."));
      };
      if (times.length > 1) body.append(h("input", {
        type: "range", min: 0, max: times.length - 1, value: index, "aria-label": "Time of departure",
        oninput: e => { index = +e.target.value; state.selected[c.id] = index; chosen.textContent = clock(times[index]); paintRows(); },
        onchange: () => options.onAction?.("time " + clock(times[index])),
      }));
      const best = o.best;
      const bestText = o.loading ? "…" : o.tooEarly ? "Available later" : !best ? "Not available" :
        best[0] === best[1] ? clock(times[best[0]]) : `${clock(times[best[0]])}–${clock(times[best[1]])}`;
      body.append(h("div", { class: "range" }, h("span", {}, clock(times[0])), chosen, h("span", {}, clock(times[times.length - 1]))),
        h("div", { class: "optimal" }, "Optimal window: " + bestText), rows);
      paintRows();
    }
    const parts = [body];
    if (pages.length > 1) {
      const at = pages.findIndex(x => x.id === c.id), other = pages[1 - at];
      parts.push(h("button", { class: "tab " + (at === 0 ? "right" : "left"), "aria-label": "Show " + other.name, onclick: () => show(other.id) }, at === 0 ? "›" : "‹"));
    }
    panel.replaceChildren(...parts);
  }
  function show(id) {
    state.currentId = id;
    options.onAction?.("opened " + commute(id).name);
    render();
  }
  function weatherRows(rows, ride) {
    const row = (title, explanation, icon, value, color, extra) => h("button", {
      class: "row", onclick: () => dialog(title, h("p", {}, explanation), [["OK"]]), "aria-label": `${title}: ${value}`,
    }, icon, h("span", { class: "value", style: `color:${color}` }, value), extra);
    const windColor = ride.tailwind > 1 ? COLORS.tail : ride.tailwind < -1 ? COLORS.head : "#555";
    rows.append(
      row("Temperature", "Lowest and highest temperature along your route during the ride.", Icons.temp(), degreesText(ride.minTemp, ride.maxTemp), COLORS.temp),
      row("Rain", "Water expected to fall on you during the ride. The drops show how hard it rains at its heaviest.", Icons.rain(ride.rainDrops), ride.rainMm.toFixed(1) + " mm", COLORS.rain),
      row("Wind", "Average wind speed. The arrow shows where it pushes you when you head to the right: green helps, red is against you.", Icons.wind(),
        Math.round(ride.windSpeed) + " m/s", COLORS.wind, Math.abs(ride.windSpeed) >= 0.5 ? Icons.arrow(ride.windAngle, windColor) : null),
      h("div", { class: "lastrow" },
        row("Daylight", "Share of the ride between sunrise and sunset. Under 100 % means you need lights.", Icons.sun(), ride.daylight + " %", COLORS.sun),
        h("button", { class: "tonal graph", "aria-label": "Open graphs", onclick: () => { options.onAction?.("opened graphs"); open({ name: "graphs" }); } }, "📈")));
  }

  function mainScreen() {
    const c = commute(state.currentId);
    if (!c) return h("div", { class: "empty" }, h("h1", {}, "No commutes yet"), button("Add new commute", () => open({ name: "add" }), "filled"));
    const mapEl = h("div", { class: "map" });
    panel = h("div", { class: "panel" });
    let startX = null, startY = null;
    panel.addEventListener("pointerdown", e => { startX = e.target.type === "range" ? null : e.clientX; startY = e.clientY; });
    panel.addEventListener("pointerup", e => {
      if (startX === null || Math.abs(e.clientX - startX) < 60 || Math.abs(e.clientX - startX) < 2 * Math.abs(e.clientY - startY)) return;
      const pages = state.commutes.filter(x => x.id === c.id || x.id === c.pairedId);
      const next = pages[pages.findIndex(x => x.id === c.id) + (e.clientX < startX ? 1 : -1)];
      if (next) show(next.id);
    });
    return h("div", { class: "main" },
      h("div", { class: "maparea" }, mapEl,
        h("div", { class: "mapbuttons" }, button("My routes", () => open({ name: "routes" })), button("Route options", () => open({ name: "options", id: c.id })))),
      panel);
  }

  function graphsScreen() {
    const o = outlooks[state.currentId];
    return h("div", { class: "page" }, o?.window ? rideCharts(o.departures.map(clock), o.rides) : null, button("Return", back));
  }
  function routesScreen() {
    return page("My routes",
      state.commutes.map(c => wide(c.name + "  ›", () => { state.currentId = c.id; options.onAction?.("opened " + c.name); home(); })),
      wide("Add new commute  +", () => open({ name: "add" })), wide("Return", back));
  }

  function optionsScreen(id) {
    const c = commute(id);
    const short = v => v.length > 14 ? v.slice(0, 14) + "…" : v;
    const setting = (label, value, run) => h("div", { class: "setting" }, h("span", {}, label), button(short(value) + "  ›", run));
    const names = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
    const days = [...c.days].sort().join("");
    const daysText = !days ? "None" : days === "12345" ? "Mon–Fri" : days === "1234567" ? "Every day" : [...c.days].sort().map(d => names[d - 1]).join(" ");
    const dateText = d => `${names[Core.weekday(d) - 1]} ${+d.slice(8)}.${+d.slice(5, 7)}.${d.slice(0, 4)}`;
    const today = Core.local(options.clock()).date;
    let schedule;
    if (c.recurring) {
      schedule = [
        setting("Days", daysText, () => {
          const boxes = names.map((n, i) => h("input", { type: "checkbox", checked: c.days.includes(i + 1) }));
          dialog("Days", h("div", { class: "scroll" }, names.map((n, i) => h("label", { class: "check" }, boxes[i], n))),
            [["Done", () => update(id, { days: names.map((_, i) => i + 1).filter(d => boxes[d - 1].checked) })]]);
        }),
        setting("Time window", `${minutesText(c.windowStart)}–${minutesText(c.windowEnd)}`,
          () => askWindow(c.windowStart, c.windowEnd, (from, to) => update(id, { windowStart: from, windowEnd: to }))),
      ];
    } else {
      schedule = [h("h2", {}, "Upcoming commutes"),
        c.dates.filter(d => d.date >= today).map(d => wide(`${dateText(d.date)} ${minutesText(d.start)}–${minutesText(d.end)}`,
          () => dialog(`Remove ${dateText(d.date)}?`, h("div"), [["Cancel"], ["Remove", () => update(id, { dates: c.dates.filter(x => x !== d) })]]))),
        wide("Add new commute  +", () => {
          const input = h("input", { type: "date", value: today, min: today });
          dialog("Date", input, [["Cancel"], ["OK", () => {
            const date = input.value;
            if (!date || date < today) return false;
            setTimeout(() => askWindow(c.windowStart, c.windowEnd, (start, end) => update(id, {
              dates: [...c.dates.filter(d => d.date >= today), { date, start, end }].sort((a, b) => a.date.localeCompare(b.date) || a.start - b.start),
            })));
          }]]);
        })];
    }
    return page("Route options",
      h("h2", {}, c.name),
      h("label", { class: "setting" }, h("span", {}, "Recurring"),
        h("input", { type: "checkbox", class: "switch", checked: c.recurring, onchange: e => update(id, { recurring: e.target.checked }) })),
      schedule,
      setting("Commute duration", c.durationMin + " min", () => askText("Commute duration (min)", c.durationMin, true,
        v => { if (/^\d+$/.test(v) && +v >= 1 && +v <= 600) update(id, { durationMin: +v }); })),
      setting("Rename", c.name, () => askText("Rename", c.name, false, v => { if (v) update(id, { name: v }); })),
      setting("Paired route", commute(c.pairedId)?.name || "None", () => {
        const others = state.commutes.filter(x => x.id !== id);
        choose("Paired route", ["None", ...others.map(x => x.name)], i => { pair(id, i ? others[i - 1].id : null); render(); });
      }),
      wide("Return", back),
      button("Delete commute", () => dialog(`Delete ${c.name}?`, h("div"), [["Cancel"], ["Delete", () => remove(id)]]), "text danger"));
  }

  function parseGpx(text) {
    const xml = new DOMParser().parseFromString(text, "application/xml");
    const read = tag => [...xml.getElementsByTagNameNS("*", tag)].map(p => ({ lat: +p.getAttribute("lat"), lon: +p.getAttribute("lon"), time: p.getElementsByTagNameNS("*", "time")[0]?.textContent }));
    let points = read("trkpt");
    if (points.length < 2) points = read("rtept");
    const times = points.map(p => Date.parse(p.time)).filter(t => !Number.isNaN(t));
    const minutes = times.length >= 2 ? Math.floor((times[times.length - 1] - times[0]) / 60000) : 0;
    const thinned = Core.thin(points.map(p => ({ lat: p.lat, lon: p.lon })));
    return { points: thinned, durationMin: minutes >= 1 && minutes <= 600 ? minutes : Math.min(600, Math.max(1, Math.round(Core.routeLengthM(thinned) / (17000 / 60)))) };
  }

  function addScreen() {
    const name = h("input", { placeholder: "Name", "aria-label": "Name", value: screen().draft || "", oninput: e => { screen().draft = e.target.value; } });
    const named = fallback => name.value.trim() || fallback;
    const next = () => "Commute " + (state.commutes.length + 1);
    return page("Add new commute", name,
      wide("Upload GPX file", () => {
        let close;
        close = dialog("Files", h("div", { class: "files" }, h("div", { class: "path" }, "📁 Downloads"),
          h("button", { class: "file", onclick: () => {
            close();
            add(makeCommute(Object.assign({ name: named(next()), source: "gpx" }, parseGpx(options.gpx.text))));
          } }, "📄 " + options.gpx.name)), [["Cancel"]]);
      }),
      wide("Choose start and finish", () => open({ name: "pick", picked: [], route: [] })),
      state.commutes.length ? wide("Use existing route", () => choose("Existing route", state.commutes.map(c => c.name), i => {
        const original = state.commutes[i];
        choose("Direction", ["Return trip (reversed)", "Same direction"], j => {
          const reversed = j === 0;
          add(makeCommute({
            name: named(original.name + (reversed ? " return" : " copy")),
            points: reversed ? [...original.points].reverse() : original.points,
            durationMin: original.durationMin, days: [...original.days], source: reversed ? "reversed" : "copy",
            windowStart: reversed ? 960 : original.windowStart, windowEnd: reversed ? 1080 : original.windowEnd,
          }), reversed && !original.pairedId ? original.id : null);
        });
      })) : null,
      wide("Return", back));
  }

  async function findRoute(s) {
    const [a, b] = s.picked;
    s.busy = true; render();
    try {
      const url = `https://routing.openstreetmap.de/routed-bike/route/v1/driving/${a.lon.toFixed(6)},${a.lat.toFixed(6)};${b.lon.toFixed(6)},${b.lat.toFixed(6)}?overview=full&geometries=geojson`;
      const found = (await (await fetchText(url)).json()).routes[0];
      s.route = Core.thin(found.geometry.coordinates.map(([lon, lat]) => ({ lat, lon })));
      s.minutes = Math.max(1, Math.round(found.duration / 60));
    } catch (e) {
      s.message = "No route found: " + e.message;
    }
    s.busy = false;
    if (screen() === s) render();
  }
  function pickScreen(s) {
    const hint = s.message || (s.busy ? "Finding a cycling route…" : !s.picked.length ? "Tap your start" : s.picked.length === 1 ? "Tap your finish" : `About ${s.minutes} min by bike`);
    const name = h("input", { placeholder: "Name", "aria-label": "Name", value: s.draft || "", oninput: e => { s.draft = e.target.value; } });
    const save = button("Save", () => add(makeCommute({ name: name.value.trim() || "Commute " + (state.commutes.length + 1), points: s.route, durationMin: s.minutes, source: "map" })), "filled");
    save.disabled = s.route.length < 2 || s.busy;
    const clear = button("Clear", () => { Object.assign(s, { picked: [], route: [], message: null, view: null }); render(); });
    clear.disabled = !!s.busy;
    return h("div", { class: "pick" }, h("div", { class: "hint" }, hint), h("div", { class: "map" }), h("div", { class: "pad" }, name),
      h("div", { class: "bar" }, button("Return", back), clear, save));
  }

  function render() {
    root.querySelectorAll(".scrim").forEach(x => x.remove());
    if (map) { const s = map.screenState; if (s) s.view = [map.getCenter(), map.getZoom()]; map.remove(); map = null; }
    panel = null;
    const s = screen();
    const view = s.name === "main" ? mainScreen() : s.name === "graphs" ? graphsScreen() : s.name === "routes" ? routesScreen() :
      s.name === "options" ? optionsScreen(s.id) : s.name === "add" ? addScreen() : pickScreen(s);
    root.replaceChildren(view);
    const c = commute(state.currentId);
    if (s.name === "main" && c) {
      drawRoute(newMap(view.querySelector(".map")), c.points, 70);
      paintMain();
      if (!outlooks[c.id]) { refresh(c.id); paintMain(); }
    }
    if (s.name === "pick") {
      const m = newMap(view.querySelector(".map"));
      m.screenState = s;
      if (s.route.length) drawRoute(m, s.route, 20); else if (s.view) m.setView(...s.view);
      s.picked.forEach((p, i) => L.marker([p.lat, p.lon], { icon: L.divIcon({ className: "pin", html: i ? "B" : "A", iconSize: [28, 28] }) }).addTo(m));
      m.on("click", e => {
        if (s.picked.length >= 2 || s.busy) return;
        s.picked.push({ lat: e.latlng.lat, lon: e.latlng.lng });
        if (s.picked.length === 2) findRoute(s); else render();
      });
    }
  }

  render();
  return { commutes: () => state.commutes, back, destroy() { if (map) map.remove(); map = null; root.replaceChildren(); } };
}
