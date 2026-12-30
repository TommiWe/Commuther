/* The app's calculations, ported from app/src/main/java/fi/commuther/core. Times are epoch seconds. */
(function (root) {
  "use strict";
  const rad = d => d * Math.PI / 180, deg = r => r * 180 / Math.PI;

  function distanceM(a, b) {
    const dLat = rad(b.lat - a.lat), dLon = rad(b.lon - a.lon);
    const h = Math.sin(dLat / 2) ** 2 + Math.cos(rad(a.lat)) * Math.cos(rad(b.lat)) * Math.sin(dLon / 2) ** 2;
    return 2 * 6371000 * Math.asin(Math.sqrt(Math.min(1, Math.max(0, h))));
  }
  function bearingDeg(a, b) {
    const lat1 = rad(a.lat), lat2 = rad(b.lat), dLon = rad(b.lon - a.lon);
    const y = Math.sin(dLon) * Math.cos(lat2);
    const x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
    return (deg(Math.atan2(y, x)) + 360) % 360;
  }
  const routeLengthM = p => p.slice(1).reduce((s, b, i) => s + distanceM(p[i], b), 0);

  function pointAt(points, fraction) {
    let left = routeLengthM(points) * Math.min(1, Math.max(0, fraction));
    for (let i = 1; i < points.length; i++) {
      const a = points[i - 1], b = points[i], d = distanceM(a, b);
      if (d > 0 && left <= d) {
        const f = left / d;
        return { lat: a.lat + (b.lat - a.lat) * f, lon: a.lon + (b.lon - a.lon) * f };
      }
      left -= d;
    }
    return points[points.length - 1];
  }
  function sampleFractions(points) {
    const n = Math.min(6, Math.max(1, Math.ceil(routeLengthM(points) / 3000)));
    return Array.from({ length: n }, (_, i) => (i + 0.5) / n);
  }
  function thin(points, minStep = 20) {
    if (points.length <= 2) return points;
    const kept = [points[0]];
    for (const p of points.slice(1, -1)) if (distanceM(kept[kept.length - 1], p) >= minStep) kept.push(p);
    kept.push(points[points.length - 1]);
    return kept;
  }

  /* rows: [[time, value], ...] in time order */
  function valueAt(rows, t, direction) {
    let lo = 0, hi = rows.length - 1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (rows[mid][0] < t) lo = mid + 1; else if (rows[mid][0] > t) hi = mid - 1; else return rows[mid][1];
    }
    if (lo === 0 || lo === rows.length) return null;
    const [t0, v0] = rows[lo - 1], [t1, v1] = rows[lo];
    if (t1 - t0 > 5400) return null;
    const f = (t - t0) / (t1 - t0);
    if (!direction) return v0 + (v1 - v0) * f;
    const turn = ((v1 - v0) % 360 + 540) % 360 - 180;
    return (v0 + turn * f + 360) % 360;
  }

  function sunElevationDeg(t, p) {
    const d = t / 86400 + 2440587.5 - 2451545.0;
    const g = rad((357.529 + 0.98560028 * d) % 360), q = (280.459 + 0.98564736 * d) % 360;
    const l = rad(q + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g)), e = rad(23.439 - 0.00000036 * d);
    const ra = Math.atan2(Math.cos(e) * Math.sin(l), Math.cos(l)), dec = Math.asin(Math.sin(e) * Math.sin(l));
    const sidereal = (18.697374558 + 24.06570982441908 * d) % 24;
    const hour = rad(sidereal * 15 + p.lon) - ra, lat = rad(p.lat);
    return deg(Math.asin(Math.sin(lat) * Math.sin(dec) + Math.cos(lat) * Math.cos(dec) * Math.cos(hour)));
  }
  function daylightPercent(start, durationMin, points) {
    const steps = Math.max(1, durationMin);
    let light = 0;
    for (let m = 0; m < steps; m++)
      if (sunElevationDeg(start + m * 60 + 30, pointAt(points, (m + 0.5) / steps)) > -0.833) light++;
    return Math.round(100 * light / steps);
  }

  /* forecasts: {temp, rain, wind, dir} rows for each fraction of the route */
  function rideWeather(points, durationMin, departures, fractions, forecasts) {
    const total = routeLengthM(points);
    let done = 0;
    const segments = [];
    for (let i = 1; i < points.length && total > 0; i++) {
      const d = distanceM(points[i - 1], points[i]);
      if (d <= 0) continue;
      segments.push({ mid: (done + d / 2) / total, share: d / total, bearing: bearingDeg(points[i - 1], points[i]) });
      done += d;
    }
    const seconds = durationMin * 60;
    const nearest = f => {
      let best = 0;
      fractions.forEach((x, i) => { if (Math.abs(x - f) < Math.abs(fractions[best] - f)) best = i; });
      return forecasts[best];
    };
    return departures.map(departure => {
      const timeAt = f => departure + Math.floor(f * seconds);
      const temps = [];
      let rainRate = 0, peak = 0, speed = 0, tail = 0, cross = 0;
      for (let i = 0; i < fractions.length; i++) {
        const t = timeAt(fractions[i]), f = forecasts[i];
        const temp = valueAt(f.temp, t), rain = valueAt(f.rain, t), wind = valueAt(f.wind, t);
        if (temp === null || rain === null || wind === null) return null;
        temps.push(temp);
        rainRate += Math.max(0, rain) / fractions.length;
        peak = Math.max(peak, rain);
        speed += wind / fractions.length;
      }
      for (const s of segments) {
        const t = timeAt(s.mid), f = nearest(s.mid);
        const wind = valueAt(f.wind, t), from = valueAt(f.dir, t, true);
        if (wind === null || from === null) return null;
        const relative = rad(from + 180 - s.bearing);
        tail += wind * Math.cos(relative) * s.share;
        cross += wind * Math.sin(relative) * s.share;
      }
      return {
        departure, minTemp: Math.min(...temps), maxTemp: Math.max(...temps),
        avgTemp: temps.reduce((a, b) => a + b, 0) / temps.length,
        rainMm: rainRate * durationMin / 60, peakRain: peak, windSpeed: speed, tailwind: tail, crosswind: cross,
        windAngle: deg(Math.atan2(cross, tail)),
        rainDrops: peak < 0.05 ? 0 : peak < 0.5 ? 1 : peak < 2 ? 2 : peak < 4 ? 3 : 4,
        daylight: daylightPercent(departure, durationMin, points),
      };
    });
  }

  function optimalWindow(rides) {
    const rain = r => Math.round(r.rainMm * 10);
    let best = -1;
    rides.forEach((r, i) => {
      if (!r) return;
      const b = rides[best];
      if (!b || (rain(r) - rain(b) || Math.round(b.tailwind * 2) - Math.round(r.tailwind * 2) || b.daylight - r.daylight) < 0) best = i;
    });
    if (best < 0) return null;
    const b = rides[best];
    const good = i => {
      const r = rides[i];
      return !!r && rain(r) <= rain(b) + 1 && r.tailwind >= b.tailwind - 0.5 && r.daylight >= b.daylight - 5;
    };
    let first = best, last = best;
    while (good(first - 1)) first--;
    while (good(last + 1)) last++;
    return [first, last];
  }

  /* Calendar arithmetic in Finnish time, whatever zone the participant's device is set to. */
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: "Europe/Helsinki", hourCycle: "h23", year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit",
  });
  function local(t) {
    const p = Object.fromEntries(parts.formatToParts(new Date(t * 1000)).map(x => [x.type, x.value]));
    return { date: `${p.year}-${p.month}-${p.day}`, minute: (+p.hour % 24) * 60 + +p.minute };
  }
  const utc = date => Date.parse(date + "T00:00:00Z") / 1000;
  function toEpoch(date, minute) {
    const guess = utc(date) + minute * 60;
    const l = local(guess);
    return guess - (utc(l.date) + l.minute * 60 - guess);
  }
  const addDays = (date, n) => new Date((utc(date) + n * 86400) * 1000).toISOString().slice(0, 10);
  const weekday = date => new Date(utc(date) * 1000).getUTCDay() || 7;

  function nextWindow(c, now) {
    const { date: today, minute } = local(now);
    const candidates = c.recurring
      ? Array.from({ length: 8 }, (_, i) => addDays(today, i)).filter(d => c.days.includes(weekday(d)))
        .map(date => ({ date, start: c.windowStart, end: c.windowEnd }))
      : [...c.dates].sort((a, b) => a.date.localeCompare(b.date) || a.start - b.start);
    return candidates.find(w => w.date > today || (w.date === today && w.end >= minute)) || null;
  }
  function departures(window, now, step = 10) {
    const all = [];
    for (let m = window.start; m <= window.end; m += step) all.push(toEpoch(window.date, m));
    const later = all.filter(t => t >= now - (step * 60 - 1));
    return later.length ? later : all.slice(-1);
  }

  /* Observations for one place: each quantity from the nearest station that reported it. */
  function historyAt(history, date, point) {
    const order = history.stations.map((s, i) => [distanceM(s, point), i]).sort((a, b) => a[0] - b[0]);
    const out = {};
    for (const name of ["temp", "rain", "wind", "dir"]) {
      const hit = order.find(([, i]) => history.days[date][i][name].length);
      out[name] = hit ? history.days[date][hit[1]][name] : [];
    }
    return out;
  }

  const api = {
    distanceM, bearingDeg, routeLengthM, pointAt, sampleFractions, thin, valueAt, sunElevationDeg,
    daylightPercent, rideWeather, optimalWindow, local, toEpoch, addDays, weekday, nextWindow, departures, historyAt,
  };
  if (typeof module === "object") module.exports = api; else root.Core = api;
})(this);
