/* Small drawing helpers shared by the app and the researcher's weather view. */
const COLORS = { temp: "#e31b1b", rain: "#3a00e6", wind: "#5b7a99", sun: "#8a6200", tail: "#1b7f2a", head: "#a5140a" };

function h(tag, attrs, ...children) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (k.startsWith("on")) el.addEventListener(k.slice(2), v);
    else if (v === true) el.setAttribute(k, "");
    else if (v !== false && v != null) el.setAttribute(k, v);
  }
  el.append(...children.flat().filter(c => c !== null && c !== undefined && c !== false));
  return el;
}

const clock = t => { const m = Core.local(t).minute; return `${Math.floor(m / 60)}:${String(m % 60).padStart(2, "0")}`; };
const minutesText = m => `${Math.floor(m / 60)}:${String(m % 60).padStart(2, "0")}`;

function svg(inner, size = 56) {
  const t = document.createElement("template");
  t.innerHTML = `<svg viewBox="0 0 100 100" width="${size}" height="${size}" fill="none" stroke-width="8" stroke-linecap="round" aria-hidden="true">${inner}</svg>`;
  return t.content.firstChild;
}
const Icons = {
  temp: () => svg(`<g stroke="${COLORS.temp}"><rect x="38" y="6" width="24" height="66" rx="12"/><circle cx="50" cy="74" r="21"/><path d="M50 34V72"/></g><circle cx="50" cy="74" r="10" fill="${COLORS.temp}"/>`),
  rain: drops => svg(`<g stroke="${COLORS.rain}"><path d="M28 62C17 64 7 55 9 45C11 36 18 31 26 32C28 17 38 8 50 9C62 10 69 18 69 29C81 27 92 35 92 46C92 57 83 63 72 62Z"/>` +
    Array.from({ length: drops }, (_, i) => { const x = 50 + (i - (drops - 1) / 2) * 19; return `<path d="M${x + 4} 73L${x - 4} 93"/>`; }).join("") + "</g>"),
  wind: () => svg(`<g stroke="${COLORS.wind}"><path d="M8 38H56a11 11 0 1 0 -10 -15"/><path d="M8 52H78a11 11 0 1 0 -10 -15"/><path d="M8 66H60a11 11 0 1 1 -10 15"/></g>`),
  sun: () => svg(`<path d="M28 62a22 22 0 0 1 44 0Z" fill="#ffe600" stroke="#000"/><path stroke="#000" d="M8 62H92M22 78H78M50 14V26M20 30l9 9M80 30l-9 9"/>`),
  arrow: (angle, color) => svg(`<path stroke="${color}" d="M12 50H86M62 26L86 50L62 74" transform="rotate(${angle} 50 50)"/>`, 44),
};

/* Two lines with their own axes. left and right: {label, color, values, min, max, digits} */
function chart(title, times, left, right) {
  const W = 360, H = 260, side = 36, top = 24, bottom = H - 34, width = W - 2 * side, n = times.length;
  const x = i => n > 1 ? side + i * width / (n - 1) : side + width / 2;
  const every = Math.max(1, Math.ceil(n / 5));
  const text = (tx, ty, color, s) => `<text x="${tx}" y="${ty}" fill="${color}" text-anchor="middle">${s}</text>`;
  let out = "";
  for (let k = 0; k <= 4; k++) {
    const y = bottom - (bottom - top) * k / 4;
    out += `<path d="M${side} ${y}H${W - side}" stroke="#ccc"/>`;
    for (const [line, tx] of [[left, side / 2 - 4], [right, W - side / 2 + 4]]) {
      const v = line.min + (line.max - line.min) * k / 4;
      out += text(tx, y + 5, line.color, Number.isInteger(v) ? v : v.toFixed(1));
    }
  }
  times.forEach((t, i) => { if (i % every === 0) out += text(x(i), H - 6, "#000", t); });
  for (const [line, offset] of [[left, -8], [right, 20]]) {
    let previous = null;
    line.values.forEach((v, i) => {
      if (v === null) { previous = null; return; }
      const f = Math.min(1, Math.max(0, (v - line.min) / (line.max - line.min)));
      const y = bottom - (bottom - top) * f;
      if (previous) out += `<path d="M${previous[0]} ${previous[1]}L${x(i)} ${y}" stroke="${line.color}" stroke-width="3"/>`;
      out += `<circle cx="${x(i)}" cy="${y}" r="4" fill="${line.color}"/>`;
      if (i % every === 0) out += text(x(i), y + offset > bottom ? y - 8 : y + offset, line.color, v.toFixed(line.digits || 0).replace(/^-(?=0(\.0+)?$)/, ""));
      previous = [x(i), y];
    });
  }
  const box = h("div", { class: "chart" }, h("h3", {}, title),
    h("div", { class: "legend" }, h("span", { style: `color:${left.color}` }, "● " + left.label),
      h("span", { style: `color:${right.color}` }, "● " + right.label)));
  const t = document.createElement("template");
  t.innerHTML = `<svg viewBox="0 0 ${W} ${H}" width="100%" font-size="15">${out}</svg>`;
  box.append(t.content.firstChild);
  return box;
}

function rideCharts(times, rides) {
  const pick = f => rides.map(r => r ? f(r) : null);
  const temp = pick(r => r.avgTemp), rain = pick(r => r.rainMm), tail = pick(r => r.tailwind), light = pick(r => r.daylight);
  const nums = a => a.filter(v => v !== null);
  const low = (a, d) => nums(a).length ? Math.min(...nums(a)) : d, high = (a, d) => nums(a).length ? Math.max(...nums(a)) : d;
  const coldest = Math.floor((low(temp, 0) - 1) / 2) * 2;
  const warmest = coldest + Math.max(1, Math.ceil((high(temp, 5) + 1 - coldest) / 4)) * 4;
  const wind = Math.max(4, Math.ceil(Math.max(-low(tail, 0), high(tail, 0)) / 2) * 2);
  return [
    chart("Temperature & rain", times,
      { label: "Avg. temperature (°C)", color: COLORS.temp, values: temp, min: coldest, max: warmest },
      { label: "Rain (mm)", color: COLORS.rain, values: rain, min: 0, max: Math.max(2, Math.ceil(high(rain, 0) / 2) * 2), digits: 1 }),
    chart("Tailwind & daylight", times,
      { label: "Tailwind (m/s)", color: COLORS.wind, values: tail, min: -wind, max: wind },
      { label: "Daylight (%)", color: COLORS.sun, values: light, min: 0, max: 100 }),
  ];
}

function degreesText(min, max) {
  const lo = Math.round(min) + 0, hi = Math.round(max) + 0;
  return lo === hi ? `${lo} °C` : lo < 0 ? `${lo} to ${hi} °C` : `${lo}–${hi} °C`;
}
