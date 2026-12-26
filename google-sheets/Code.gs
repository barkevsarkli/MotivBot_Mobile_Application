/**
 * MotivBot study results: a Google Apps Script web app bound to the study's Google Sheet.
 *
 * The Android app POSTs {"token": "...", "record": {...}} when a result is shown, again when the
 * participant leaves the messages (their likes and comment), and once more when the post-test (SAM and state
 * self-esteem) is finished. All
 * records carry the same session_id, and this script keeps one row per session_id in the "Results" tab,
 * in whichever order they arrive. A new key in a record becomes a new column at the end, so the sheet
 * needs no setup beyond the TOKEN property.
 *
 * Setup and deployment: docs/google-sheets.md. Script property TOKEN must equal MOTIVBOT_RESULTS_TOKEN
 * in the app's local.properties.
 *
 * Every column has a rule (RULES): a record with a column the app never sends, or a value outside its
 * range, is refused as a whole, so a leaked token cannot fill the sheet with made-up scores, thousands of
 * columns or formulas in the header row.
 *
 * Replies are JSON: {"ok": true} once stored; {"ok": false, "error": "unauthorized" | "bad_request"}, or
 * {"ok": false, "error": "invalid", "field": "<column>"} when refused, which the app does not retry until
 * it next starts. Anything else (a lock timeout, a quota error page) makes the app retry later.
 */

const SHEET_NAME = 'Results';
const KEY = 'session_id';

/** The app's largest record is a few kilobytes; a far larger body is refused before it is parsed. */
const MAX_BODY_LENGTH = 100000;

/** The same limits as ResultRecord.kt in the app, which never sends more: message_1 ... message_50. */
const MESSAGE_NUMBER = '([1-9]|[1-4][0-9]|50)';
const MAX_MESSAGE_LENGTH = 2000;
const MAX_CATEGORY_LENGTH = 100;
const MAX_MESSAGE_SCORE = 100;
/** The text the participant writes about themselves: at most 2000 graphemes in the app, cut to this many characters. */
const MAX_EMOTION_TEXT_LENGTH = 5000;
/** The optional comment on the messages. */
const MAX_COMMENT_LENGTH = 2000;

const DIMENSIONS = [
  'Anxiety_Fear_Worry',
  'Depression_Hopelessness_Sadness',
  'Self_Esteem_Issue',
  'Positive_Affect',
  'Negative_Affect',
];

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
/** java.time.Instant.toString(): 2026-11-28T09:30:00Z, with up to nine digits of a second. */
const ISO_INSTANT = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?Z$/;

const integer = (min, max) => (value) => Number.isInteger(value) && value >= min && value <= max;
const oneOf = (...allowed) => (value) => allowed.indexOf(value) >= 0;

/**
 * The columns the app sends and the values each may hold. Any column may be null (the app reserves
 * columns that a later upload fills), except session_id. The pattern alone decides whether a column may
 * exist, so even null values cannot add columns the app never sends.
 */
const RULES = [
  [/^session_id$/, (value) => typeof value === 'string' && UUID.test(value)],
  [/^completed_at$/, (value) => typeof value === 'string' && ISO_INSTANT.test(value) && !isNaN(new Date(value).getTime())],
  // SAM: 1 to 9 on each scale, before and after the messages.
  [/^sam_(pre|post)_(valence|arousal|dominance)$/, integer(1, 9)],
  // Brief State Self-Esteem Scale: each item's score, 1 to 7 (items 2-6 already reversed), and their sum.
  [/^sse_(pre|post)_[1-6]$/, integer(1, 7)],
  [/^sse_(pre|post)_total$/, integer(6, 42)],
  [/^gender$/, oneOf('Male', 'Female', 'Not specified')],
  [/^age$/, integer(18, 100)],
  // The text the participant wrote about themselves before the questionnaires, and the app's language.
  [/^emotion_text$/, (value) => typeof value === 'string' && value.length <= MAX_EMOTION_TEXT_LENGTH],
  [/^language$/, oneOf('tr', 'fa')],
  // Every questionnaire answer is the value of one of four options, 0 to 3.
  [/^(phq9_[1-9]|attention_check|gad7_[1-7]|rses_([1-9]|10))$/, integer(0, 3)],
  [/^phq9_total$/, integer(0, 27)],
  [/^gad7_total$/, integer(0, 21)],
  [/^rses_total$/, integer(0, 30)],
  // The model's estimates, 0 to 1, and their levels.
  [new RegExp('^(' + DIMENSIONS.join('|') + ')$'), (value) => typeof value === 'number' && value >= 0 && value <= 1],
  [new RegExp('^(' + DIMENSIONS.join('|') + ')_level$'), oneOf('No', 'Low', 'High')],
  // `backup`: the model could not be reached, so the messages are the app's own and the estimates are empty.
  [/^message_source$/, oneOf('model', 'backup')],
  [/^backup_reason$/, oneOf('offline', 'network', 'service_starting', 'service_busy', 'quota', 'server_error')],
  [new RegExp('^message_' + MESSAGE_NUMBER + '$'), (value) => typeof value === 'string' && value.length <= MAX_MESSAGE_LENGTH],
  // Each message's category (e.g. Emotional Validation) and the pipeline's score for it, about 2 to 4.
  [new RegExp('^message_' + MESSAGE_NUMBER + '_category$'), (value) => typeof value === 'string' && value.length <= MAX_CATEGORY_LENGTH],
  [
    new RegExp('^message_' + MESSAGE_NUMBER + '_relevance$'),
    (value) => typeof value === 'number' && isFinite(value) && Math.abs(value) <= MAX_MESSAGE_SCORE,
  ],
  [new RegExp('^message_' + MESSAGE_NUMBER + '_feedback$'), oneOf('like', 'dislike')],
  // The participant's optional comment on the messages; empty when they deleted it again.
  [/^message_comment$/, (value) => typeof value === 'string' && value.length <= MAX_COMMENT_LENGTH],
  // Sent by builds that still asked the reflection questions: 1 (much worse) to 5 (much better).
  [/^feedback_(self_esteem|fear_and_worry|happiness_and_hope|stress)$/, integer(1, 5)],
];

/** RSES items 3, 5, 8, 9 and 10 are worded the other way round and count 3 - value. */
const RSES_REVERSE_ITEMS = [3, 5, 8, 9, 10];

function doPost(e) {
  if (!e || !e.postData || typeof e.postData.contents !== 'string' || e.postData.contents.length > MAX_BODY_LENGTH) {
    return reply({ ok: false, error: 'bad_request' });
  }
  let body;
  try {
    body = JSON.parse(e.postData.contents);
  } catch (error) {
    return reply({ ok: false, error: 'bad_request' });
  }

  const token = PropertiesService.getScriptProperties().getProperty('TOKEN');
  if (!token || !body || body.token !== token) return reply({ ok: false, error: 'unauthorized' });

  const record = body.record;
  if (!record || typeof record !== 'object' || Array.isArray(record) || typeof record[KEY] !== 'string' || !record[KEY]) {
    return reply({ ok: false, error: 'bad_request' });
  }
  const field = invalidField(record);
  if (field) return reply({ ok: false, error: 'invalid', field: field.slice(0, 64) });

  // One writer at a time, so two uploads of the same session cannot both append a row.
  const lock = LockService.getScriptLock();
  lock.waitLock(30000);
  try {
    upsert(resultsSheet(), record);
    SpreadsheetApp.flush();
  } finally {
    lock.releaseLock();
  }
  return reply({ ok: true });
}

/**
 * The first column whose value breaks its rule, or that the app never sends; null when the record is
 * valid. A total must also be the sum of its answers, which must all be there.
 */
function invalidField(record) {
  for (const key of Object.keys(record)) {
    const value = record[key];
    const rule = RULES.find(([pattern]) => pattern.test(key));
    if (!rule) return key;
    if (isEmpty(value)) {
      if (key === KEY) return key;
      continue;
    }
    if (!rule[1](value)) return key;
  }
  if (!totalMatches(record, 'phq9', 9, (value) => value)) return 'phq9_total';
  if (!totalMatches(record, 'gad7', 7, (value) => value)) return 'gad7_total';
  if (!totalMatches(record, 'rses', 10, (value, item) => (RSES_REVERSE_ITEMS.indexOf(item) >= 0 ? 3 - value : value))) {
    return 'rses_total';
  }
  // The app sends the state self-esteem items already scored, so their total is a plain sum.
  if (!totalMatches(record, 'sse_pre', 6, (value) => value)) return 'sse_pre_total';
  if (!totalMatches(record, 'sse_post', 6, (value) => value)) return 'sse_post_total';
  return null;
}

/** True when `<prefix>_total` is empty, or equals the scored sum of `<prefix>_1` ... `<prefix>_<count>`. */
function totalMatches(record, prefix, count, score) {
  const total = record[prefix + '_total'];
  if (isEmpty(total)) return true;
  let sum = 0;
  for (let item = 1; item <= count; item++) {
    const value = record[prefix + '_' + item];
    if (isEmpty(value)) return false;
    sum += score(value, item);
  }
  return sum === total;
}

/** Lets you check the deployment URL in a browser. Returns no data. */
function doGet() {
  return ContentService.createTextOutput('MotivBot results endpoint is running.');
}

function reply(object) {
  return ContentService.createTextOutput(JSON.stringify(object)).setMimeType(ContentService.MimeType.JSON);
}

function resultsSheet() {
  const spreadsheet = SpreadsheetApp.getActiveSpreadsheet();
  const sheet = spreadsheet.getSheetByName(SHEET_NAME) || spreadsheet.insertSheet(SHEET_NAME);
  if (sheet.getLastRow() === 0) {
    sheet.getRange(1, 1).setValue(KEY);
    sheet.setFrozenRows(1);
  }
  return sheet;
}

/** Adds the record as a row, or fills in the row that already has its session_id. */
function upsert(sheet, record) {
  const header = sheet.getRange(1, 1, 1, Math.max(sheet.getLastColumn(), 1)).getValues()[0].map(String);
  const columns = header.slice();
  Object.keys(record).forEach((key) => {
    if (columns.indexOf(key) < 0) columns.push(key);
  });

  if (columns.length > header.length) {
    if (columns.length > sheet.getMaxColumns()) {
      sheet.insertColumnsAfter(sheet.getMaxColumns(), columns.length - sheet.getMaxColumns());
    }
    sheet.getRange(1, header.length + 1, 1, columns.length - header.length).setValues([columns.slice(header.length)]);
  }

  const row = findRow(sheet, columns.indexOf(KEY) + 1, record[KEY]);
  if (row === 0) {
    sheet.appendRow(columns.map((key) => (isEmpty(record[key]) ? '' : cell(key, record[key]))));
    return;
  }

  // Write only the cells this record has, in contiguous runs, so the other upload's values and any
  // columns the researchers added themselves (notes, formulas) are left alone.
  let start = -1;
  let values = [];
  const flush = () => {
    if (start >= 0) sheet.getRange(row, start + 1, 1, values.length).setValues([values]);
    start = -1;
    values = [];
  };
  columns.forEach((key, index) => {
    if (isEmpty(record[key])) {
      flush();
      return;
    }
    if (start < 0) start = index;
    values.push(cell(key, record[key]));
  });
  flush();
}

/** The sheet row holding sessionId, or 0. */
function findRow(sheet, keyColumn, sessionId) {
  if (sheet.getLastRow() < 2) return 0;
  const match = sheet
    .getRange(2, keyColumn, sheet.getLastRow() - 1, 1)
    .createTextFinder(sessionId)
    .matchEntireCell(true)
    .findNext();
  return match ? match.getRow() : 0;
}

function isEmpty(value) {
  return value === null || value === undefined;
}

/**
 * Numbers and booleans are stored as they are. `*_at` timestamps become dates. Every other string is
 * stored as literal text, so a participant's text is never read as a formula, number or date.
 */
function cell(key, value) {
  if (typeof value !== 'string' || value === '') return value;
  if (/_at$/.test(key)) {
    const date = new Date(value);
    if (!isNaN(date.getTime())) return date;
  }
  return "'" + value;
}
