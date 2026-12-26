// Tests for Code.gs. Run with: node --test google-sheets/test/Code.test.js
//
// Code.gs runs in Google's Apps Script, so it is loaded here into a plain V8 context with small stand-ins
// for the Google services it calls. app-records.json holds the records the Android app uploads; the app's
// SheetContractTest keeps it up to date.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const TOKEN = 'test-token';
const appRecords = JSON.parse(fs.readFileSync(path.join(__dirname, 'app-records.json'), 'utf8'));

/** Code.gs with the Google services replaced; `stored` collects what would be written to the sheet. */
function loadScript() {
  const stored = [];
  const context = vm.createContext({
    PropertiesService: { getScriptProperties: () => ({ getProperty: () => TOKEN }) },
    LockService: { getScriptLock: () => ({ waitLock() {}, releaseLock() {} }) },
    SpreadsheetApp: { flush() {} },
    ContentService: {
      MimeType: { JSON: 'json' },
      createTextOutput: (text) => ({ text, setMimeType() { return this; } }),
    },
  });
  vm.runInContext(fs.readFileSync(path.join(__dirname, '..', 'Code.gs'), 'utf8'), context);
  context.resultsSheet = () => ({});
  context.upsert = (sheet, record) => stored.push(record);
  return { script: context, stored };
}

function post(script, body) {
  const contents = typeof body === 'string' ? body : JSON.stringify(body);
  return JSON.parse(script.doPost({ postData: { contents } }).text);
}

const { script } = loadScript();
const result = appRecords.result;
const withValue = (key, value) => ({ ...result, [key]: value });

test('accepts every record the app uploads', () => {
  for (const name of ['result', 'backupResult', 'reactions', 'postTest']) {
    assert.equal(script.invalidField(appRecords[name]), null, name);
  }
  const { script: fresh, stored } = loadScript();
  assert.deepEqual(post(fresh, { token: TOKEN, record: result }), { ok: true });
  assert.equal(stored.length, 1);
});

test('refuses a wrong token before looking at the record', () => {
  assert.deepEqual(post(script, { token: 'nope', record: { junk: 1 } }), { ok: false, error: 'unauthorized' });
});

test('refuses a body far larger than any record', () => {
  const body = JSON.stringify({ token: TOKEN, record: result, padding: 'x'.repeat(200000) });
  assert.deepEqual(post(script, body), { ok: false, error: 'bad_request' });
});

test('refuses a record with a value outside its range and names the column', () => {
  const { script: fresh, stored } = loadScript();
  assert.deepEqual(post(fresh, { token: TOKEN, record: withValue('sam_pre_valence', 10) }), {
    ok: false,
    error: 'invalid',
    field: 'sam_pre_valence',
  });
  assert.equal(stored.length, 0);
});

test('keeps every column within its range', () => {
  const invalid = [
    ['session_id', 'not-a-uuid'],
    ['session_id', null],
    ['completed_at', 'yesterday'],
    ['completed_at', '2026-13-45T99:99:99Z'],
    ['sam_pre_valence', 0],
    ['sam_post_dominance', 10],
    ['sam_pre_arousal', 4.5],
    ['sam_pre_arousal', '4'],
    ['sse_pre_1', 0],
    ['sse_pre_6', 8],
    ['sse_pre_3', 2.5],
    ['sse_pre_total', 43],
    ['gender', 'Robot'],
    ['age', 17],
    ['age', 101],
    ['emotion_text', 'x'.repeat(5001)],
    ['emotion_text', 42],
    ['message_comment', 'x'.repeat(2001)],
    ['message_comment', 42],
    ['language', 'fr'],
    ['language', 'TR'],
    ['phq9_1', 4],
    ['phq9_1', -1],
    ['attention_check', 4],
    ['gad7_7', 3.5],
    ['rses_10', 4],
    ['phq9_total', 28],
    ['Anxiety_Fear_Worry', 1.2],
    ['Anxiety_Fear_Worry', -0.1],
    ['Anxiety_Fear_Worry', '0.5'],
    ['Negative_Affect_level', 'Medium'],
    ['message_1', 'x'.repeat(2001)],
    ['message_1', 42],
    ['message_source', 'server'],
    ['backup_reason', 'unknown'],
    ['message_1_feedback', 'love'],
    ['message_1_category', 'x'.repeat(101)],
    ['message_1_category', 3],
    ['message_1_relevance', '2.5'],
    ['message_1_relevance', 100.5],
    ['message_1_relevance', -101],
  ];
  for (const [key, value] of invalid) {
    assert.equal(script.invalidField(withValue(key, value)), key, `${key} = ${JSON.stringify(value)}`);
  }
});

test('accepts the ends of each range', () => {
  const valid = [
    ['sam_pre_valence', 1],
    ['sam_post_dominance', 9],
    ['sse_post_1', 1],
    ['sse_post_6', 7],
    ['age', 18],
    ['age', 100],
    ['gender', 'Not specified'],
    ['emotion_text', 'x'.repeat(5000)],
    ['emotion_text', 'امروز خیلی خسته و نگران هستم'],
    ['message_comment', 'x'.repeat(2000)],
    ['message_comment', ''],
    ['language', 'tr'],
    ['language', 'fa'],
    ['Anxiety_Fear_Worry', 0],
    ['Anxiety_Fear_Worry', 1],
    ['message_1', ''],
    ['message_50', 'son mesaj'],
    ['message_1_category', 'Emotional Validation'],
    ['message_1_relevance', 2.992],
    ['message_50_relevance', -1.5],
    ['completed_at', '2026-11-18T11:06:40Z'],
    ['completed_at', '2026-11-18T11:06:40.123456789Z'],
    ['feedback_stress', 5],
  ];
  for (const [key, value] of valid) {
    assert.equal(script.invalidField(withValue(key, value)), null, `${key} = ${JSON.stringify(value)}`);
  }
});

test('refuses columns the app never sends, even empty ones', () => {
  for (const key of ['=HYPERLINK("https://example.test")', 'notes', 'message_0', 'message_51', 'message_01', 'message_51_category', 'message_1_score', 'phq9_10', 'gad7_8', 'sse_pre_0', 'sse_pre_7', 'sse_mid_1', '__proto__x']) {
    assert.equal(script.invalidField(withValue(key, null)), key, key);
  }
});

test('a total must be the sum of its answers', () => {
  assert.equal(script.invalidField(withValue('phq9_total', 11)), 'phq9_total');
  assert.equal(script.invalidField(withValue('gad7_total', 13)), 'gad7_total');
  // Without reverse scoring the RSES answers would add up to 15, not the 24 the app sends.
  assert.equal(script.invalidField(withValue('rses_total', 15)), 'rses_total');
  // A total without its answers cannot be checked, so it is refused.
  const { phq9_1, ...withoutAnItem } = result;
  assert.equal(script.invalidField(withoutAnItem), 'phq9_total');
  // An unfinished scale has no total.
  assert.equal(script.invalidField({ ...withValue('gad7_3', null), gad7_total: null }), null);
});

test('the state self-esteem total is the sum of the scored items', () => {
  const items = [1, 2, 3, 4, 5, 6].map((item) => result['sse_pre_' + item]);
  assert.ok(items.every(Number.isInteger), 'the app record holds every pre-test item');
  const sum = items.reduce((total, value) => total + value, 0);
  assert.equal(result.sse_pre_total, sum);
  assert.equal(script.invalidField(withValue('sse_pre_total', sum + 1)), 'sse_pre_total');
  const { sse_pre_4, ...withoutAnItem } = result;
  assert.equal(script.invalidField(withoutAnItem), 'sse_pre_total');
  // The post-test fills its own total; until then the result leaves it empty.
  assert.equal(result.sse_post_total, null);
  const post = appRecords.postTest;
  assert.equal(post.sse_post_total, [1, 2, 3, 4, 5, 6].reduce((total, item) => total + post['sse_post_' + item], 0));
  assert.equal(script.invalidField({ ...post, sse_post_total: post.sse_post_total - 1 }), 'sse_post_total');
});
