# Storing study results in Google Sheets

The Android app uploads every finished assessment to a Google Sheet owned by the study. It sends one row
per assessment, keyed by a random `session_id`. The row is written when the result is shown, filled in
again when the participant leaves the messages (their likes and comment), and once more when they finish the
post-test (SAM and state self-esteem).
Nothing is uploaded unless the participant ticked the consent box on the welcome screen.

```
app ──POST {token, record}──▶ Apps Script web app (google-sheets/Code.gs) ──▶ "Results" tab of the sheet
```

The app talks to a small Apps Script attached to the sheet. It never holds a Google credential, so the
APK contains nothing that can read the sheet.

## 1. Create the sheet and the script

1. Create a new Google Sheet with the account that should own the data (for example, the professor's
   university account). Name it, e.g. "MotivBot results".
2. In the sheet, open **Extensions → Apps Script**.
3. Replace the contents of `Code.gs` with [`google-sheets/Code.gs`](../google-sheets/Code.gs) from this
   repo, then save.
4. Open **Project Settings** (gear icon) → **Script properties** → **Add script property**:
   - Property: `TOKEN`
   - Value: the same value as `MOTIVBOT_RESULTS_TOKEN` in `MotivBot_final/local.properties`
     (`grep MOTIVBOT_RESULTS_TOKEN MotivBot_final/local.properties`). To make a new one:
     `openssl rand -hex 24`.

## 2. Deploy it as a web app

1. **Deploy → New deployment → Select type: Web app**.
2. **Execute as: Me**. **Who has access: Anyone**. Choose "Anyone", not "Anyone with a Google account":
   participants are not signed in to Google in the app. The token is what keeps other senders out.
3. **Deploy** and approve the permissions (the script needs access to this spreadsheet only).
4. Copy the **Web app URL**. It ends in `/exec`. Opening it in a browser should show "MotivBot results
   endpoint is running."

When you change `Code.gs` later, use **Deploy → Manage deployments → Edit → Version: New version**. This
keeps the same URL. **New deployment** would give you a different URL, and the apps already installed
would keep posting to the old one.

## 3. Build the APK with the URL

In `MotivBot_final/local.properties`:

```properties
MOTIVBOT_RESULTS_URL=https://script.google.com/macros/s/<deployment id>/exec
MOTIVBOT_RESULTS_TOKEN=<same value as the TOKEN script property>
```

Then raise `versionCode` in `app/build.gradle.kts` (every time the uploaded columns change, so an old APK
can be told apart from a new one) and build the APK again (`./gradlew assembleRelease`).
A build without `MOTIVBOT_RESULTS_URL` prints a warning and uploads nothing. The APK you already sent out
has no URL in it, so participants need the new APK.

### iOS

`./run_ios.sh` copies both values from `MotivBot_final/local.properties` into `MotivBot.local.xcconfig`, which is
ignored by git and read by the Xcode project. To write that file by hand, break up the `//` of the URL, which
would start a comment in an xcconfig file:

```
MOTIVBOT_RESULTS_URL = https:/$()/script.google.com/macros/s/<deployment id>/exec
MOTIVBOT_RESULTS_TOKEN = <same value as the TOKEN script property>
```

A build with these values uploads real rows, also from the simulator. `UPLOADS=0 ./run_ios.sh` builds without them.

## What a row holds

Everything the participant answers, including the text in which they describe themselves before the
questionnaires, and the language the assessment was taken in. The SAM columns come first, then the state
self-esteem columns, each before and after side by side.

| Columns | Content |
| --- | --- |
| `session_id` | Random ID of the assessment. It cannot be traced back to a person. It joins the three uploads into one row |
| `completed_at` | When the result was shown |
| `sam_pre_valence`, `sam_pre_arousal`, `sam_pre_dominance` | The SAM test (Self-Assessment Manikin) answered after the welcome screen, before the emotion text, 1–9 on each scale. Valence: 1 very unhappy, 5 neutral, 9 very happy. Arousal: 1 very calm / sleepy, 5 moderately alert, 9 very excited. Dominance: 1 no control, 5 moderate control, 9 complete control. The even numbers lie between two figures |
| `sam_post_valence`, `sam_post_arousal`, `sam_post_dominance` | The same SAM test after the motivational sentences, on the same scales. Subtract the `sam_pre_*` value to see the change. Empty until the participant finishes the post-test, the last step of the session |
| `sse_pre_1` … `sse_pre_6`, `sse_pre_total` | The Brief State Self-Esteem Scale (BSSES-6), answered right after the SAM pre-test. The participant answers each item from 1 (strongly disagree) to 7 (strongly agree); the sheet holds the **score**, not the answer: item 1 ("I am pleased with my appearance right now") as answered, items 2–6 (worded negatively) as 8 − answer. So a higher score always means higher self-esteem. The total is the sum of the six scores, 6–42. Example: answers 6, 5, 6, 3, 4, 7 are stored as 6, 3, 2, 5, 4, 1, total 21 |
| `sse_post_1` … `sse_post_6`, `sse_post_total` | The same scale after the SAM post-test, scored the same way. Subtract `sse_pre_total` to see the change. Empty until the participant finishes the post-test |
| `gender`, `age` | `Male`, `Female` or `Not specified`, and the age |
| `emotion_text` | The text the participant wrote about themselves on the first screen, before the PHQ-9, GAD-7 and RSES, as it was sent to the model (spaces at the start and end removed). App 2.1 filled the same column |
| `phq9_1` … `phq9_9`, `phq9_total` | PHQ-9 answers, 0 (not at all) to 3 (nearly every day), and their total, 0–27 |
| `attention_check` | The attention check ("answer 'not at all'"): 0 means it was answered correctly |
| `gad7_1` … `gad7_7`, `gad7_total` | GAD-7 answers, 0 (not at all) to 3 (nearly every day), and their total, 0–21 |
| `rses_1` … `rses_10`, `rses_total` | Rosenberg self-esteem answers as chosen, 3 (strongly agree) to 0 (strongly disagree), and the total, 0–30, with items 3, 5, 8, 9 and 10 reversed |
| `Anxiety_Fear_Worry`, `Depression_Hopelessness_Sadness`, `Self_Esteem_Issue`, `Positive_Affect`, `Negative_Affect` | The model's estimate for each dimension, 0–1 |
| `…_level` | The same estimate as a level: `No` (< 0.25), `Low` (< 0.5) or `High` |
| `message_source`, `backup_reason` | `model` when the messages come from the model. `backup` when the app could not reach it and showed its own messages, chosen from the questionnaire totals; the model's estimates and the message scores are empty then, and `backup_reason` says why: `offline`, `network`, `service_starting`, `service_busy`, `quota` or `server_error`. App 2.7 and later. Analyse `backup` rows separately: Özet marks them, and the main averages in Ortalamalar include them, but its last table compares the two |
| `message_1`, `message_2`, … | The suggested motivational sentences, in the order the pipeline returned them (the app shows them grouped by category, but the numbers follow the pipeline) |
| `message_1_category`, `message_2_category`, … | The pipeline's category for the message with the same number, e.g. `Emotional Validation`, `Cognitive Reframing`, `Action-Oriented Encouragement` |
| `message_1_relevance`, `message_2_relevance`, … | The pipeline's score for that message (about 2 to 4; higher means the pipeline found it a better match). App 2.1 filled the same columns |
| `message_1_feedback`, `message_2_feedback`, … | `like` (swiped right or 👍) or `dislike` (swiped left or 👎) for the message with the same number. Empty if the participant did not rate that message. Sent when the participant moves on to the post-test |
| `message_comment` | The optional comment the participant wrote under the messages, about all of them together. Sent with the likes. Empty if they wrote nothing |
| `language` | The language the assessment was taken in: `tr` (Turkish) or `fa` (Persian). The last key of the result upload. App 2.1 filled the same column |

The script adds a key it has not seen before as a new column at the end. If your sheet already has rows
from an earlier version, the new columns appear on the right instead of at the start; drag them where you
want them (the script finds columns by their header, not their position), or start a fresh `Results` tab.
The old `feedback_*` columns get no new values.

Times are stored as dates in the sheet's time zone (**File → Settings**). Text is stored as plain text, so
a participant's text is never read as a formula. You can add your own columns (notes, formulas) to the
right. The script only writes the columns it knows.

## Delivery

Each upload is saved on the phone first and sent by Android's WorkManager. If the phone is offline, the
upload waits for a connection. If Google returns an error, it retries with growing delays, even after the
app is closed. The file is deleted once the script replies `{"ok": true}`. If the script refuses the row
(wrong token, or a value it does not accept), the upload stays on the phone and is sent again the next time
the app opens. That way, rows are not lost while the setup is being fixed.

## Value checks

The token is built into the APK, so anyone who has the APK can find it. The script therefore checks
every record before it writes anything, and refuses the whole record if one column fails:

- Only the columns in the table above are accepted (plus the `feedback_*` columns older builds sent).
  Any other column is refused, even with an empty value, so no one can add columns or put a formula in
  the header row.
- Each value must be in its range: SAM 1–9, state self-esteem scores 1–7 and totals 6–42, every
  questionnaire answer 0–3, age 18–100, the model's
  estimates 0–1, `gender`, the levels, `message_source`, `backup_reason`, `like` / `dislike` and `language` (`tr` / `fa`) from their fixed
  lists, `session_id` a UUID, `completed_at` a date, `emotion_text` up to 5000 characters, `message_comment` up to 2000, at most 50
  messages of up to 2000 characters, each category up to 100 characters and each message score a number
  between -100 and 100.
- `phq9_total`, `gad7_total` and `rses_total` must equal the sum of their answers (RSES with items 3,
  5, 8, 9 and 10 reversed), and `sse_pre_total` / `sse_post_total` the sum of their six scores, so a
  made-up total is refused.
- A body over 100 KB is refused before it is read.

A refused record gets `{"ok": false, "error": "invalid", "field": "<column>"}`, which names the first
column that failed. The app never sends values outside these ranges: it leaves out a model estimate
outside 0–1 or a message score beyond ±100, and sends at most 50 messages, each cut to 2000 characters
(categories to 100). The emotion text is at most 2000 graphemes in the app; it is cut to 5000 characters,
which only matters for text made almost entirely of emoji or combining marks.

These checks stop junk rows, impossible scores and broken sheets. They cannot tell a careful fake that
uses valid values from a real participant, so check the attention check and look for odd patterns
before the analysis.

`google-sheets/test/app-records.json` holds the records the app sends. The app's `SheetContractTest`
keeps it in step with `ResultRecord.kt`, and `node --test google-sheets/test/Code.test.js` checks that
the script accepts all of them and refuses values outside each range. Run both after changing either
side, then deploy a new version of the script (see step 2).

## Yanıtlar, Özet, Özet TR / FA and Ortalamalar tabs

The script writes only to **Results**. Five more tabs read from it with formulas, so nobody has to copy
data by hand:

- **Yanıtlar** shows each session whose result was shown (`completed_at` filled), one row each, with every
  answer in the order the app asks them: SAM before, self-esteem before, age and gender, the participant's
  own text about themselves (`emotion_text`), PHQ-9, the
  attention check, GAD-7, RSES, the model's estimates, each message with its category, score and feedback,
  SAM after and self-esteem after. Row 1 holds a Turkish label for each column; row 2 holds the Results
  column it reads, matched by name, so the order of the columns in Results does not matter. A name such as
  `message_1|message_1_text` reads the first column that has a value, which keeps the messages of app 2.1
  (stored as `message_N_text`). The single formula in A3 fills the table up to column BY. Then come six
  calculated columns (keys `fark_*`, `begenilen`, `begenilmeyen`): the change from before to after for the
  three SAM scales and the self-esteem total, and how many messages the participant liked and disliked.
  The last four columns, CF to CI, are the `language` of the assessment, the `message_comment`, the
  `message_source` and the `backup_reason`; their own formulas in row 3 look them up in Results by the session
  ID and the name in row 2. To add a column, add its Results name in row 2 (and a label in
  row 1) before the calculated columns and widen the `$A$2:$BY$2` range in A3.
- **Özet** has one row per participant with the totals rather than the single answers: age and gender,
  the participant's own text, the PHQ-9, GAD-7 and RSES totals, whether the attention check was passed, SAM and self-esteem before,
  after and their change, the model's level and score for each dimension, and each message with its
  category, score and the participant's like or dislike, and last the language, the comment, and whether the messages
  came from the model or were backup messages (`Hazır söz`) and why. An empty `message_source` counts as `Model`,
  because apps before 2.7 had no backup messages. It reads Yanıtlar by the
  names in its row 2.
- **Özet TR** and **Özet FA** are Özet limited to the Turkish and the Persian assessments, with the same
  columns. Rows without a `language` (app 2.2 to 2.5 did not send it) are sorted by the script of their first
  message: Arabic letters mean Persian, anything else Turkish. A change to the formula in Özet has to be made
  in both of these tabs too.
- **Ortalamalar** summarises Yanıtlar: participants, age and gender, failed attention checks, before and
  after averages for those who did both tests, the questionnaire totals, the model's estimates and the
  share of liked messages. The last table compares sessions with messages from the model and with backup
  messages. It refers to Yanıtlar by column letter, so adding a column to Yanıtlar means
  updating it too.

Do not type into these tabs: the formulas would stop filling them. Rows in Results without `completed_at`
(sessions that never reached the result) are left out.

## Data protection

The rows contain health data: the model's estimates of anxiety, low mood and self-esteem, and the
participant's own text about how they feel, which can name people, places or other details that identify
them. Before you share the APK:

- Have the consent text checked (`consent_body`, `consent_agree` in `res/values/strings.xml` and
  `res/values-fa/strings.xml`) against the study's ethics approval and KVKK / GDPR requirements. It must
  say that the texts the participant writes are stored in the sheet. Up to app 2.5 it said the emotion text
  was not stored; since 2.6 it names the text, the language and the comment. When the consent changes what
  is stored, raise `SavedSession.CURRENT_CONSENT_VERSION`, so unfinished assessments start over and ask again.
- Share the sheet only with the research team. Do not publish it to the web or share it by link.
- With random IDs, a participant cannot later ask for their own row to be deleted. If the ethics approval
  requires that, the app would have to show the ID to the participant.
- An assessment that was started in app 2.0 (before the consent existed) is not resumed; the participant
  starts again and sees the consent.
