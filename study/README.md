# Commuther evaluation version

A web copy of the app wrapped in a usability study. Participants only need a browser.

- Study: https://tommiwe.github.io/Commuther/
- Weather on the study days (for the researcher): https://tommiwe.github.io/Commuther/weather.html

## Collecting results (once)

1. Create an empty Google Sheet.
2. Open **Extensions → Apps Script**, replace the code with [`apps-script.gs`](apps-script.gs) and save.
3. **Deploy → New deployment → Web app**. Execute as **Me**, who has access **Anyone**. Authorise it.
4. Put the web app URL (ends in `/exec`) into `endpoint` in [`web/config.js`](web/config.js) and publish again.

Until step 4 is done the page shows "TEST MODE" and sends nothing.
Do one trial run afterwards and check that a row appears. **File → Download → CSV** gives the CSV.

Add `?reset=1` to the address to start over in a browser that has already been used.

## What is measured

| Column | Meaning |
|---|---|
| `stage` | How far the participant got (`intro1` consented, `done1`, `intro2`, `clothes`, `ratings`, `thanks` finished) |
| `*_seconds` | From pressing Start to pressing Finish, including time spent rereading the task |
| `*_clicks` | Finished taps and drags on the app. The task, finish and confirm buttons are not counted |
| `*_actions` | Timestamped list of those taps and slider changes |
| `task1_success`, `task1_errors` | See below |
| `task1_paired` | Whether the two commutes were paired (not required by the task) |

Task 1 succeeds when a commute made from the GPX file leaves 6:00–8:00 and another commute, running
from the finish back to the start (within 500 m), leaves 15:00–17:00. Extra commutes are listed in
`task1_commutes` but do not fail the task.

## Differences from the Android app

- Task 2 uses FMI observations, so the "forecast" is exactly what happened. Temperature, wind and rain
  come from the nearest of Helsinki Kumpula and Helsinki-Vantaa airport.
- In task 2 every participant starts with the same two paired commutes.
- The study route is the GPX track without heart rate and elevation, with 300 m cut from each end.
- Times are always Finnish time.
