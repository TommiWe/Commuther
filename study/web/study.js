/* The evaluation: consent, tasks, forms and measurements around the app. */
(function () {
  "use strict";
  const KEY = "commuther-study-v1";
  const EMAIL = "tommi.weck@helsinki.fi";
  const DATES = Object.keys(window.HISTORY.days).sort();
  const stage = document.getElementById("stage");
  const bar = document.getElementById("studybar");
  const banner = document.getElementById("banner");
  const gpx = { name: "Morning_commute.gpx", text: window.ROUTE_GPX };
  const now = () => Math.floor(Date.now() / 1000);

  if (new URLSearchParams(location.search).has("reset")) {
    try { localStorage.removeItem(KEY); } catch (e) { /* storage unavailable */ }
    history.replaceState(null, "", location.pathname);
  }
  let data;
  try { data = JSON.parse(localStorage.getItem(KEY)); } catch (e) { data = null; }
  data = data || { step: "code", record: {}, commutes: [], metrics: null, sent: true };
  const save = () => { try { localStorage.setItem(KEY, JSON.stringify(data)); } catch (e) { /* keep going in memory */ } };
  const record = data.record;
  let app = null;

  /* ---------- sending ---------- */
  let sending = Promise.resolve();
  function submit() {
    record.stage = data.step;
    record.updated_at = new Date().toISOString();
    data.sent = false;
    save();
    if (!window.CONFIG.endpoint) return sending;
    const body = JSON.stringify(record);
    // A plain-text body keeps this a "simple" request, which Apps Script accepts from other sites.
    sending = sending.then(async () => {
      try {
        const response = await fetch(window.CONFIG.endpoint, { method: "POST", body, keepalive: body.length < 60000 });
        const answer = await response.json();
        if (!answer.ok) throw new Error(answer.error);
        if (JSON.parse(body).updated_at === record.updated_at) data.sent = true;
      } catch (e) {
        console.warn("Could not send results", e);
      }
      save();
    });
    return sending;
  }

  function go(step) { data.step = step; save(); show(); }

  /* ---------- measuring ---------- */
  function startMetrics() { data.metrics = { started: Date.now(), clicks: 0, views: 0, actions: [] }; }
  const seconds = () => Math.round((Date.now() - data.metrics.started) / 100) / 10;
  function logAction(label) {
    if (!data.metrics || data.metrics.actions.length >= 300) return;
    const s = Math.floor(seconds());
    data.metrics.actions.push(`${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")} ${label}`);
    save();
  }
  // Every finished tap or drag on the app itself counts as one click. The study's own buttons do not.
  stage.addEventListener("pointerup", e => {
    if (!app || !data.metrics) return;
    data.metrics.clicks++;
    const target = e.target.closest("button, input, select, label, .leaflet-container");
    if (target && target.type !== "range") {
      logAction("tap " + (target.classList.contains("leaflet-container") ? "map" :
        (target.getAttribute("aria-label") || target.textContent || target.type || "").trim().slice(0, 40)));
    }
    save();
  }, true);

  /* ---------- the app inside the study ---------- */
  function mountApp(historyDate) {
    const root = h("div", { class: "app" });
    stage.replaceChildren(root);
    // In task 2 the clock starts at 6:00 on the sampled day and then runs normally.
    const offset = historyDate ? Core.toEpoch(historyDate, 360) - Math.floor(data.metrics.started / 1000) : 0;
    app = createApp(root, {
      commutes: data.commutes, history: historyDate, gpx, onAction: logAction,
      clock: () => now() + offset,
      onChange: commutes => { data.commutes = commutes; save(); },
    });
  }

  function taskbar(text, finishLabel, finish) {
    bar.hidden = false;
    bar.replaceChildren(
      text ? h("button", { class: "tonal", onclick: () => { data.metrics.views++; save(); overlay("Your task", text); } }, "Show task") : h("span", {}, "Explore freely"),
      h("button", { class: "filled", onclick: finish }, finishLabel));
  }
  function overlay(title, text, buttons) {
    const back = h("div", { class: "scrim study" });
    back.append(h("div", { class: "dialog" }, h("h2", {}, title), h("p", {}, text),
      h("div", { class: "actions" }, (buttons || [["Close"]]).map(([label, run]) =>
        h("button", { class: "text", onclick: () => { back.remove(); run?.(); } }, label)))));
    document.getElementById("frame").append(back);
  }
  const confirmFinish = run => overlay("Finish task?", "You cannot return to this task afterwards.", [["Not yet"], ["Finish", run]]);

  /* ---------- task 1 ---------- */
  const TASK1 = "Create a new commute using a GPX file stored in this test version. The departure time window should be 6:00 to 8:00. Create also a return commute. The departure time window should be 15:00 to 17:00. Once you have completed the task, press finish task.";
  const task2Text = () => {
    const d = new Date(record.task2_date + "T12:00:00Z").toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long", year: "numeric", timeZone: "UTC" });
    return `It is the morning of ${d}. You are working flexitime and commuting by bicycle. Using the app, decide what to wear and pack with you and when to leave for work. You will have to fill the choices on a form after you are ready.`;
  };

  function assess(commutes) {
    const track = Core.thin([...new DOMParser().parseFromString(gpx.text, "application/xml").getElementsByTagNameNS("*", "trkpt")]
      .map(p => ({ lat: +p.getAttribute("lat"), lon: +p.getAttribute("lon") })));
    const start = track[0], end = track[track.length - 1];
    const has = (c, from, to) => c.recurring ? c.windowStart === from && c.windowEnd === to && c.days.length > 0
      : c.dates.some(d => d.start === from && d.end === to);
    const windowText = c => c.recurring ? `${minutesText(c.windowStart)}-${minutesText(c.windowEnd)}${c.days.length ? "" : " with no days selected"}`
      : c.dates.length ? c.dates.map(d => `${d.date} ${minutesText(d.start)}-${minutesText(d.end)}`).join(", ") : "no dates";
    const near = (a, b) => Core.distanceM(a, b) < 500;
    const problems = [];
    const uploads = commutes.filter(c => c.source === "gpx");
    const morning = uploads.find(c => has(c, 360, 480)) || uploads[0];
    if (!morning) problems.push("no commute was created from the GPX file");
    else if (!has(morning, 360, 480)) problems.push(`wrong time window for morning commute (${windowText(morning)}, expected 6:00-8:00)`);
    const others = commutes.filter(c => c !== morning);
    const returns = others.filter(c => near(c.points[0], end) && near(c.points[c.points.length - 1], start));
    const back = returns.find(c => has(c, 900, 1020)) || returns[0];
    if (!back) {
      const same = others.find(c => near(c.points[0], start) && near(c.points[c.points.length - 1], end));
      problems.push(same ? "return commute goes in the same direction as the morning commute" :
        others.length ? "no commute runs back from the finish to the start" : "no return commute was created");
    } else if (!has(back, 900, 1020)) {
      problems.push(`wrong time window for return commute (${windowText(back)}, expected 15:00-17:00)`);
    }
    return {
      task1_success: problems.length === 0,
      task1_errors: problems.join("; "),
      task1_paired: !!(morning && back && morning.pairedId === back.id),
      task1_commutes: commutes.map(c => `${c.name} [${c.source}, ${windowText(c)}]`).join("; "),
    };
  }

  function takeMetrics(prefix) {
    const m = data.metrics;
    record[prefix + "_seconds"] = seconds();
    record[prefix + "_clicks"] = m.clicks;
    record[prefix + "_task_views"] = m.views;
    record[prefix + "_actions"] = m.actions.join(" | ");
    data.metrics = null;
  }

  /* The two commutes every participant has in task 2, whatever they did before. */
  function standardCommutes() {
    const thinned = Core.thin([...new DOMParser().parseFromString(gpx.text, "application/xml").getElementsByTagNameNS("*", "trkpt")]
      .map(p => ({ lat: +p.getAttribute("lat"), lon: +p.getAttribute("lon"), time: Date.parse(p.textContent) })), 0);
    const points = Core.thin(thinned.map(p => ({ lat: p.lat, lon: p.lon })));
    const duration = Math.floor((thinned[thinned.length - 1].time - thinned[0].time) / 60000);
    const make = (id, name, pts, from, to, pairedId) => ({ id, name, points: pts, durationMin: duration, recurring: true, days: [1, 2, 3, 4, 5], windowStart: from, windowEnd: to, dates: [], pairedId });
    return [make("morning", "Morning commute", points, 360, 480, "return"), make("return", "Return commute", [...points].reverse(), 900, 1020, "morning")];
  }

  /* ---------- screens ---------- */
  function sheet(title, ...children) {
    bar.hidden = true;
    const el = h("div", { class: "sheet" }, h("h1", {}, title), ...children);
    stage.replaceChildren(el);
    el.scrollTop = 0;
  }
  const next = (label, run, disabled) => h("button", { class: "filled wide", onclick: run, disabled }, label);

  const screens = {
    code() {
      const input = h("input", { maxlength: 4, autocomplete: "off", autocapitalize: "characters", "aria-label": "Identification code", class: "code" });
      const button = next("Continue", () => { record.code = input.value; go("consent"); }, true);
      input.addEventListener("input", () => { button.disabled = !/^\S{4}$/.test(input.value); });
      sheet("Commuther study", h("p", {}, "Enter your identification code (4 characters)."), input, button);
    },

    consent() {
      const list = items => h("ul", {}, items.map(i => h("li", {}, i)));
      const rows = [["Step", "What happens", "How long"],
        ["Task 1", "You set up two commutes in the app.", "about 3 min"],
        ["Exploring", "You try the app freely.", "as long as you like"],
        ["Task 2", "You choose a departure time and clothes for a given day with the help of the app.", "about 5 min"],
        ["Forms", "You fill in your choices and rate the app.", "about 3 min"]];
      const box = h("input", { type: "checkbox" });
      const button = next("Continue", () => {
        Object.assign(record, {
          session_id: Array.from(crypto.getRandomValues(new Uint8Array(8)), b => b.toString(16).padStart(2, "0")).join(""),
          consent_at: new Date().toISOString(), user_agent: navigator.userAgent, screen_size: `${innerWidth}x${innerHeight}`,
        });
        data.step = "intro1";
        submit();
        show();
      }, true);
      box.addEventListener("change", () => { button.disabled = !box.checked; });
      sheet("Consent form",
        h("h2", {}, "1. Introduction & Purpose"),
        h("p", {}, "You are being asked to take part in a study that supports building a non-commercial interactive system for the course CSM-13401 Human–Computer Interaction. The aim of this experiment is to collect qualitative and quantitative data for evaluation of a web test version of the Commuther app."),
        h("h2", {}, "2. Study Procedures"),
        h("table", {}, rows.map((r, i) => h("tr", {}, r.map(c => h(i ? "td" : "th", {}, c))))),
        h("h2", {}, "3. Risks"), h("p", {}, "The study involves no foreseeable risks."),
        h("h2", {}, "4. Confidentiality"),
        list(["The test version records how long each step takes, what you tap and how many times, whether a task was completed, your answers to the forms, and your browser type and screen size. Your screen and voice are not recorded.",
          "The records are saved under your identification code, not your name. They are sent over the internet after each step to a Google Sheets spreadsheet kept by the researcher, and a copy stays in this browser.",
          "The page is hosted on GitHub Pages. The app contacts OpenStreetMap, its cycling route service and the Finnish Meteorological Institute to show maps, routes and weather. These services see your IP address and the locations shown or searched.",
          "The results will be added to the report of the project after all identifying information has been removed. This report will be submitted for course personnel to be reviewed.",
          "Claude AI was used to build this test version.",
          "The results of this study will be discussed in the final report."]),
        h("h2", {}, "5. Participant rights"),
        list(["You have the right to withdraw from the study at any point by closing the page. To have what was already sent deleted, email the researcher with your identification code.",
          "You have the right to receive all material gathered or derived from the study session."]),
        h("p", {}, "Contact: " + EMAIL),
        h("label", { class: "check agree" }, box, "I have read and understood the terms of this study, and I will participate voluntarily."),
        button);
    },

    intro1() {
      sheet("Task 1", h("p", { class: "task" }, "Task 1: " + TASK1),
        next("Start", () => { data.commutes = []; startMetrics(); go("task1"); }));
    },
    task1() {
      mountApp(null);
      taskbar("Task 1: " + TASK1, "Finish task", () => confirmFinish(() => {
        Object.assign(record, assess(data.commutes));
        takeMetrics("task1");
        data.step = "done1";
        submit();
        show();
      }));
    },
    done1() {
      sheet("Task 1", h("p", { class: "task" }, "Task finished. Next, you have time to explore the application before the final task."),
        next("Explore the app", () => { startMetrics(); go("explore"); }));
    },
    explore() {
      mountApp(null);
      taskbar(null, "Next task", () => overlay("Move to the final task?", "You cannot return to exploring afterwards.", [["Not yet"], ["Move on", () => {
        record.explore_seconds = seconds();
        record.explore_clicks = data.metrics.clicks;
        record.explore_actions = data.metrics.actions.join(" | ");
        data.metrics = null;
        record.task2_date = DATES[crypto.getRandomValues(new Uint32Array(1))[0] % DATES.length];
        data.step = "intro2";
        submit();
        show();
      }]]));
    },
    intro2() {
      sheet("Task 2", h("p", { class: "task" }, "Task 2: " + task2Text()),
        h("p", {}, "The app now has a morning and a return commute set up for you."),
        next("Start", () => { data.commutes = standardCommutes(); startMetrics(); go("task2"); }));
    },
    task2() {
      mountApp(record.task2_date);
      taskbar("Task 2: " + task2Text(), "Finish task", () => confirmFinish(() => {
        takeMetrics("task2");
        data.formStarted = Date.now();
        data.step = "clothes";
        submit();
        show();
      }));
    },

    clothes() {
      const groups = [
        ["feet", "Feet", ["Regular socks", "Wool-cushioned socks", "Wool socks", "Shoes", "Hiking boots", "Winter boots", "Rain boots"]],
        ["hands", "Hands", ["Fabric gloves", "Fingerless gloves", "Slim gloves", "Winter gloves"]],
        ["legs", "Legs", ["Thermal underpants", "Long underpants", "Shorts", "Leggings", "Pants", "Jeans", "Outdoor pants", "Rain pants", "Snow pants"]],
        ["head_neck", "Head and neck", ["Headband", "Beanie", "Neck gaiter", "Scarf"]],
        ["torso", "Torso", ["Tank top", "T-shirt", "Thermal shirt", "Long-sleeve T-shirt", "Sweater", "Hoodie", "Wool sweater", "Windbreaker", "Spring jacket", "Rain jacket", "Puffer jacket"]],
        ["visibility", "Visibility", ["Bicycle light", "Hi-vis vest"]],
      ];
      const form = h("form", {},
        h("label", { class: "field" }, "Time of departure", h("input", { type: "time", name: "departure_time", required: true })),
        groups.map(([key, title, items]) => h("fieldset", {}, h("legend", {}, title),
          items.map(item => h("label", { class: "check" }, h("input", { type: "checkbox", name: key, value: item }), item)),
          h("label", { class: "field" }, "Other", h("input", { type: "text", name: key + "_other" })))),
        h("button", { class: "filled wide", type: "submit" }, "Submit"));
      form.addEventListener("submit", e => {
        e.preventDefault();
        const answers = new FormData(form);
        record.departure_time = answers.get("departure_time");
        for (const [key] of groups) {
          record[key] = answers.getAll(key).join(", ");
          record[key + "_other"] = answers.get(key + "_other").trim();
        }
        record.form_seconds = Math.round((Date.now() - data.formStarted) / 1000);
        data.step = "ratings";
        submit();
        show();
      });
      sheet("What did you choose?", h("p", {}, "Tick everything you would wear or pack, and give the time you would leave for work."), form);
    },

    ratings() {
      const scale = (name, question, low, high) => h("fieldset", {}, h("legend", {}, question),
        h("div", { class: "scale" }, [1, 2, 3, 4, 5].map(n => h("label", {}, h("input", { type: "radio", name, value: n, required: true }), String(n)))),
        h("div", { class: "ends" }, h("span", {}, "1 = " + low), h("span", {}, "5 = " + high)));
      const form = h("form", {},
        scale("ease_new_commute", "How easy is it to make a new commute?", "very difficult", "very easy"),
        scale("efficiency_weather", "How efficient is it to assess the weather?", "very inefficient", "very efficient"),
        scale("recommend", "How likely would you be to recommend the app to a bike commuter?", "very unlikely", "very likely"),
        h("label", { class: "field" }, "Additional feedback (optional)", h("textarea", { name: "feedback", rows: 4 })),
        h("button", { class: "filled wide", type: "submit" }, "Submit"));
      form.addEventListener("submit", e => {
        e.preventDefault();
        const answers = new FormData(form);
        for (const key of ["ease_new_commute", "efficiency_weather", "recommend"]) record[key] = +answers.get(key);
        record.feedback = answers.get("feedback").trim();
        data.step = "thanks";
        submit();
        show();
      });
      sheet("Task 2 completed", h("p", {}, "Task 2 is completed. Finally, please rate the app."), form);
    },

    thanks() {
      const status = h("div", { class: "status" });
      sheet("Thank you!", h("p", {}, "Thank you for participating in the study."),
        h("p", {}, "If you have any questions about the study, contact ", h("a", { href: "mailto:" + EMAIL }, EMAIL), "."),
        status);
      const paint = () => {
        if (!window.CONFIG.endpoint) {
          status.replaceChildren(h("p", { class: "error" }, "Test mode: nothing was sent."), next("Download test CSV", downloadCsv));
        } else if (data.sent) {
          status.replaceChildren(h("p", {}, "Your answers have been sent. You can close the page."));
        } else {
          status.replaceChildren(h("p", { class: "error" }, "Your answers have not reached us yet. Check your connection and try again."),
            next("Send again", () => { status.replaceChildren(h("p", {}, "Sending…")); submit().then(paint); }));
        }
      };
      if (window.CONFIG.endpoint && !data.sent) { status.replaceChildren(h("p", {}, "Sending…")); sending.then(paint); } else paint();
    },
  };

  function downloadCsv() {
    const keys = Object.keys(record), cell = v => `"${String(v).replace(/"/g, '""')}"`;
    const link = h("a", { download: "commuther-test.csv", href: URL.createObjectURL(new Blob([keys.map(cell).join(",") + "\r\n" + keys.map(k => cell(record[k])).join(",") + "\r\n"], { type: "text/csv" })) });
    document.body.append(link);
    link.click();
    link.remove();
  }

  function show() {
    document.querySelectorAll(".scrim").forEach(x => x.remove());
    app?.destroy();
    app = null;
    screens[data.step]();
  }

  // The phone's back button moves back inside the app instead of leaving the study.
  history.pushState(null, "");
  addEventListener("popstate", () => { history.pushState(null, ""); app?.back(); });
  banner.hidden = !!window.CONFIG.endpoint;
  if (window.CONFIG.endpoint && !data.sent) submit();
  if (data.step === "thanks" && window.CONFIG.endpoint && !data.sent) sending.then(show);
  show();
})();
