// Receives study results and keeps one row per participant session in this spreadsheet.
const COLUMNS = [
  "session_id", "code", "stage", "updated_at", "consent_at",
  "task1_seconds", "task1_clicks", "task1_success", "task1_errors",
  "explore_seconds", "explore_clicks",
  "task2_date", "task2_seconds", "task2_clicks",
  "departure_time", "feet", "feet_other", "hands", "hands_other", "legs", "legs_other",
  "head_neck", "head_neck_other", "torso", "torso_other", "visibility", "visibility_other", "form_seconds",
  "ease_new_commute", "efficiency_weather", "recommend", "feedback",
  "task1_paired", "task1_commutes", "task1_task_views", "task2_task_views",
  "task1_actions", "explore_actions", "task2_actions", "screen_size", "user_agent",
];
const STAGES = ["intro1", "done1", "intro2", "clothes", "ratings", "thanks"];

function doPost(e) {
  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const record = JSON.parse(e.postData.contents);
    if (!/^[0-9a-f]{16}$/.test(record.session_id)) throw new Error("bad session id");
    const sheet = SpreadsheetApp.getActiveSpreadsheet().getSheets()[0];
    if (sheet.getLastRow() === 0) sheet.appendRow(COLUMNS);
    const ids = sheet.getRange(1, 1, sheet.getLastRow(), 1).getValues().map(r => r[0]);
    let row = ids.indexOf(record.session_id) + 1;
    if (row === 0) row = sheet.getLastRow() + 1;
    // A late, older message must not overwrite a newer one.
    else if (STAGES.indexOf(record.stage) < STAGES.indexOf(sheet.getRange(row, 3).getValue())) return reply({ ok: true });
    const values = COLUMNS.map(name => safe(record[name]));
    const range = sheet.getRange(row, 1, 1, COLUMNS.length);
    range.setNumberFormat("@"); // plain text, so codes like 0012 and dates stay as typed
    range.setValues([values]);
    return reply({ ok: true });
  } catch (error) {
    return reply({ ok: false, error: String(error) });
  } finally {
    lock.releaseLock();
  }
}

// Stops typed answers from being run as spreadsheet formulas.
function safe(value) {
  if (value === undefined || value === null) return "";
  const text = String(value).slice(0, 45000);
  return /^[=+\-@]/.test(text) ? "'" + text : text;
}

function reply(body) {
  return ContentService.createTextOutput(JSON.stringify(body)).setMimeType(ContentService.MimeType.JSON);
}
