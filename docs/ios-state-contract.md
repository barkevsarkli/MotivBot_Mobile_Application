# iOS state contract (integration → design)

This lists what the UI reads and calls on `WellBeingViewModel` (`@Environment(WellBeingViewModel.self)`) and
`LocalizationManager` (`@Environment(LocalizationManager.self)`). Both are created once in `MindWellApp`, and the
view model holds the same `LocalizationManager` instance as `viewModel.localization`.

The app supports **Turkish (`tr`) and Persian (`fa`) only**. English was removed.

## Screens

`viewModel.currentScreen: AppScreen`: `.emotionInput` (the first screen), `.questionnaire`, `.loading`, `.result`.
`ContentView` puts three more screens in front of them, as in the Android app:

- the welcome screen, until the participant starts;
- the pre-test (`StateTestView`), while `currentScreen == .emotionInput` and `isPreTestDone` is false;
- the post-test (`StateTestView`), while `currentScreen == .result` and `isTakingPostTest` is true.

## Consent and daily limit

| Read / call | Meaning |
|---|---|
| `viewModel.hasConsented`, `setConsent(_:)` | Start needs it, and nothing is uploaded without it. A restart clears it. |
| `viewModel.analysesLeftToday` | 0 to 3. At 0 Start is disabled. `refreshDailyLimit()` runs when the app comes to the foreground. |

A saved session without the current consent (`SavedSession.currentConsentVersion`), or past the emotion text without a
complete pre-test, cannot be resumed. That includes every session saved by version 1.0.

## Pre-test and post-test

Nine pages: three SAM scales (1-9), then the six BSSES-6 items (1-7).

| Read / call | Meaning |
|---|---|
| `preTest`, `preSelfEsteem`, `postTest`, `postSelfEsteem` | The answers, nil until chosen. |
| `ratePreTest`, `ratePreSelfEsteem`, `finishPreTest()`, `reopenPreTest()` | `finishPreTest()` does nothing until every page has an answer. |
| `continueToPostTest()`, `ratePostTest`, `ratePostSelfEsteem`, `leavePostTest()`, `finishPostTest()` | `finishPostTest()` completes the session (`isCompleted`). |

## Language

| Read / call | Meaning |
|---|---|
| `viewModel.canChangeLanguage: Bool` | **Show the language toggle only while this is true.** It is true only on `.emotionInput`, before the user types, and when no resumable session is waiting. |
| `localization.isLocked: Bool` | The lock itself. While locked, `toggleLanguage()` / `setLanguage(_:)` do nothing, so hiding the toggle is cosmetic. |
| `localization.currentLanguage: AppLanguage` | `.turkish` / `.persian`. This is now `private(set)`. |
| `localization.layoutDirection` | Already applied at the root in `MindWellApp` (fa means `.rightToLeft`). |

Lock rules: typing the first character of the emotion text locks the language. Clearing the text while still on the first
screen unlocks it again, so a user who started in the wrong language is not stuck. Proceeding to the questionnaire
locks it until `restartAssessment()`. A resumed session restores its saved language and stays locked.

## Emotion text (first screen)

| Read | Meaning |
|---|---|
| `viewModel.canProceedEmotion: Bool` | Enables Next. It requires 10–2000 characters **in the app's language**. |
| `viewModel.emotionTextStatus` | `.tooShort`, `.tooLong`, `.wrongLanguage` or `.valid`. |
| `viewModel.emotionTextWarningKey: String?` | The key to show under the text field, or nil. `emotion_wrong_language` means the text is not in the chosen language. `emotion_too_long` takes `%d` = `PredictionRequest.textLengthRange.upperBound` (2000). |

Why: the Space picks the language of the motivational messages from the text alone. The app copies the Space's
detection rule (`PipelineLanguage`), so Turkish text needs a Turkish letter (ç ğ ı ö ş ü) or two common Turkish words.
Persian text needs >30 % Arabic-script characters.

## Save & resume

| Read / call | Meaning |
|---|---|
| `viewModel.resumableSession: ResumableSession?` | Set at launch when an unfinished assessment exists (younger than 7 days). It has `language`, `startedAt`, `answeredQuestions` and `totalQuestions`. While it is non-nil, show a **Continue / Start over** prompt on the first screen. |
| `viewModel.continueSession()` | Restores the language (locked), text, answers and position. If all questions were answered, it goes straight to `.loading` and resubmits. |
| `viewModel.startOver()` | Deletes the saved session and stays on the first screen. |

Saving is automatic (debounced 500 ms, and flushed when the app leaves the foreground). The UI does nothing.

If a **last result** exists at launch (and no session), the app opens on `.result` with the result restored. That
result is kept until `restartAssessment()`. `submittedRequest` and `csvFileURL` are **not** restored after a relaunch.

## Loading / errors

`viewModel.analysisPhase`:

| Case | UI |
|---|---|
| `.idle` | — |
| `.connecting` | Generic loading text |
| `.modelWakingUp` | **Renamed from `.modelStarting`.** The Space is starting (up to about 1 min). `LoadingView` already shows `loading_model_starting`. |
| `.analysing` | The job is queued or running |
| `.failed(AnalysisError)` | Show `localization.localizedString(error.messageKey)` and a retry button calling `await viewModel.submitForAnalysis()`. |

`AnalysisError` replaces `MotivBotAPIError` in the UI:

| Case | `messageKey` |
|---|---|
| `.offline` | `error_server_unreachable` |
| `.serviceWakingUp` | `error_model_loading` |
| `.serviceBusy` | `error_service_busy` (rate limit) |
| `.dailyLimitReached` | `error_daily_limit` (takes 3). No retry button: `isOverForToday` is true. |
| `.dailyQuotaReached` | `error_daily_quota`. No retry button. |
| `.unexpected` | `error_generic` |

When the model cannot be reached (`MotivBotAPIError.backupReason` is not nil), the app shows no error. It goes to
`.result` with backup messages (`BackupMessages`, the same 75 texts as Android). In practice only the daily limit and
`.unexpected` reach the screen as errors.

Retries (backoff 1 s → 2 s → 4 s … within about 90 s) happen inside the service. The UI never retries on its own except
through the retry button.

## Results

| Read | Meaning |
|---|---|
| `viewModel.prediction` / `viewModel.elevatedRisk` | As before. `elevatedRisk` is now stored (it survives relaunch). |
| `viewModel.resultSummary: ResultSummary?` | **Export model for PDF / image.** It has `date`, `language`, `dimensions: [DimensionResult]` (each with `dimension`, `level`, `titleKey`, `messageKey`, `tone`, and no percentages), `messages: [PredictionResponse.Message]` (`text`, `category`, `author?`), `elevatedRisk`, and `ResultSummary.disclaimerKey` (`result_disclaimer`). It contains no free text and no answers. |
| `prediction.backupReason` | Not nil for backup messages. `emotions` is empty then, and `backup_messages_note` is shown. |
| `reactToMessage(_:_:)`, `messageReactions` | Like (swipe right) or dislike (swipe left), keyed by the index in `prediction.messages`. The directions are the same in Persian. |
| `setMessageComment(_:)`, `messageComment` | The optional comment, at most 2000 UTF-16 units. |
| `PredictionResponse.Message.author: String?` | New. The quote's author, which can be shown as attribution. |

`restartAssessment()` cancels a running analysis, then deletes the saved session, the last result and the CSV, and unlocks the language.

## Uploads

`FileResultUploader` queues each record in Application Support (`Uploads/`) and posts it to the study sheet: the result
when it is shown, the likes and the comment on leaving the messages, and the post-test on completion. `ResultRecord`
builds the same columns as Android; `StudyTests` compares them with `google-sheets/test/app-records.json`.
The URL and token come from `MotivBot.local.xcconfig` (see `docs/google-sheets.md`). Without them nothing is uploaded.

## New localization keys (tr + fa, `/* MARK: integration */`)

`error_service_busy`, `emotion_wrong_language`, `emotion_too_long` (`%d`), `resume_title`, `resume_body`,
`resume_continue`, `resume_start_over`.

## Open questions

1. **Gender "prefer not to say" = 0.5.** The apps send `Non-binary`, which the Space accepts since December 2026
   (checked on 27 December 2026 with Turkish and Persian text). The Space inserts the string into the model prompt.
   In a check with one text per language, the Turkish text scored lower with `Non-binary` than with `Kadın` or
   `Erkek` (depression 0.70 against 0.81), and the Persian text scored about the same. Still open: compare more
   texts, because the support card depends on the depression score.
2. **ZeroGPU quota.** Anonymous quota is per IP. No token will be embedded in the app.
