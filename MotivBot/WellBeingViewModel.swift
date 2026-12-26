import Foundation
import SwiftUI
import Observation

@MainActor
@Observable
class WellBeingViewModel {
    
    
    var currentScreen: AppScreen = .emotionInput
    /// Starting to type locks the language; clearing the text on the first screen unlocks it again.
    var emotionText: String = "" {
        didSet {
            guard emotionText != oldValue else { return }
            updateLanguageLock()
            scheduleSave()
        }
    }
    var isDarkMode: Bool = false
    
    /// When the participant agreed, on the welcome screen, to their results being stored in the study sheet.
    /// Starting needs it, and nothing is uploaded without it.
    private(set) var consentedAt: Date?
    var hasConsented: Bool { consentedAt != nil }

    // The pre-test and post-test: the SAM scales, then the state self-esteem items (BSSES-6).
    private(set) var preTest = SAMAnswers()
    private(set) var preSelfEsteem = SelfEsteemAnswers()
    /// True once the participant moved on from the pre-test to the emotion text.
    private(set) var isPreTestDone = false
    private(set) var postTest = SAMAnswers()
    private(set) var postSelfEsteem = SelfEsteemAnswers()
    /// True from leaving the messages until the post-test completes the session.
    private(set) var isTakingPostTest = false

    var isPreTestComplete: Bool { preTest.isComplete && preSelfEsteem.isComplete }
    var isPostTestComplete: Bool { postTest.isComplete && postSelfEsteem.isComplete }

    // Questionnaire state
    var currentSectionIndex: Int = 0
    var currentQuestionIndex: Int = 0
    var selectedOptionId: Int? = nil
    var scaleValue: Int = 5
    var freeTextAnswer: String = ""
    var answers: [UserAnswer] = []
    var gridAnswers: [Int: Int] = [:]  // questionId -> selectedOptionId for allAtOnce sections
    
    // Analysis state
    enum AnalysisPhase: Equatable {
        case idle
        case connecting
        /// The Space is starting; this can take about a minute.
        case modelWakingUp
        case analysing
        case failed(AnalysisError)

        var isInProgress: Bool {
            switch self {
            case .connecting, .modelWakingUp, .analysing: return true
            case .idle, .failed: return false
            }
        }
    }

    var analysisPhase: AnalysisPhase = .idle
    var prediction: PredictionResponse? = nil
    /// The request that produced `prediction`. Not restored after relaunch.
    var submittedRequest: PredictionRequest? = nil
    /// When `prediction` arrived.
    private(set) var resultDate: Date? = nil

    /// The result's row in the study sheet. Random, so a row cannot be traced to a person.
    private(set) var sessionId: String?

    /// Shows the support card; see `isElevatedRisk`.
    private(set) var elevatedRisk: Bool = false

    /// Any answer above "not at all" on PHQ-9 item 9 (self-harm), or a likely presence of depression in the
    /// text. Without the model's estimate (backup messages) the PHQ-9 total stands in for the text.
    static func isElevatedRisk(_ prediction: PredictionResponse, request: PredictionRequest) -> Bool {
        if prediction.backupReason != nil {
            return request.selfHarmItem >= 1 || request.phq9Score >= BackupMessages.phq9Cutoff
        }
        let depression = prediction.probability(for: .depression) ?? 0
        return request.selfHarmItem >= 1 || depression >= PredictionResponse.presentThreshold
    }

    /// The result for PDF / image export, or nil before a result exists.
    var resultSummary: ResultSummary? {
        guard let prediction, let resultDate else { return nil }
        return ResultSummary(prediction: prediction, date: resultDate, language: localization.currentLanguage, elevatedRisk: elevatedRisk)
    }

    #if DEBUG
    /// The raw error behind the last `.failed` phase. Debug builds only.
    @ObservationIgnored private(set) var debugLastError: Error?
    #endif

    // Language
    /// The language can change only on the first screen, before the assessment starts.
    /// The UI should show the language toggle only while this is true.
    var canChangeLanguage: Bool {
        currentScreen == .emotionInput && !localization.isLocked && resumableSession == nil
    }

    // Save & resume
    /// A saved, unfinished assessment found at launch. Offer `continueSession()` or `startOver()`.
    private(set) var resumableSession: ResumableSession? = nil
    
    // Result state
    /// Like or dislike per message, keyed by the message's place in `prediction.messages`.
    private(set) var messageReactions: [Int: MessageReaction] = [:]
    /// The participant's optional comment on the messages, uploaded with the likes.
    private(set) var messageComment: String = ""
    /// True once a comment was uploaded, so deleting it afterwards clears it in the sheet too.
    @ObservationIgnored private var hasUploadedComment = false
    /// The message on top of the deck, and whether the swipe tip was shown. Kept here because the post-test
    /// replaces the result screen, and the participant can come back.
    var messageDeckIndex = 0
    var hasShownSwipeTip = false
    /// How many more analyses this phone may run today; see `DailyLimit`.
    private(set) var analysesLeftToday = DailyLimit.analysesPerDay
    @ObservationIgnored private var analysisTimes: [Date] = []
    var isCompleted: Bool = false
    var showShareSheet: Bool = false
    var csvFileURL: URL? = nil
    
    // MARK: - Services
    
    private let service: PredictionServicing
    let localization: LocalizationManager
    private let store: SessionStoring
    private let saveDelay: Duration
    private let now: () -> Date
    private let uploader: ResultUploading
    /// Decides when a day starts, for the daily limit.
    private let calendar: () -> Calendar

    @ObservationIgnored private var pendingSession: (session: SavedSession, answers: [UserAnswer])?
    @ObservationIgnored private var saveTask: Task<Void, Never>?
    @ObservationIgnored private var analysisTask: Task<PredictionResponse, Error>?

    /// Restores a saved session (as `resumableSession`) or the last result on creation.
    /// Retries while the Space wakes up are handled by the service.
    init(
        service: PredictionServicing? = nil,
        localization: LocalizationManager? = nil,
        store: SessionStoring? = nil,
        saveDelay: Duration = .milliseconds(500),
        now: @escaping () -> Date = Date.init,
        uploader: ResultUploading? = nil,
        calendar: @escaping () -> Calendar = { .current }
    ) {
        self.service = service ?? MotivBotAPIService()
        self.localization = localization ?? LocalizationManager()
        self.store = store ?? FileSessionStore()
        self.saveDelay = saveDelay
        self.now = now
        self.uploader = uploader ?? DisabledResultUploader()
        self.calendar = calendar
        analysisTimes = self.store.loadAnalysisTimes()
        refreshDailyLimit()
        restoreSavedState()
        self.uploader.retryPending()
    }
    
    // MARK: - Data
    
    let sections = TestData.sections
    
    
    
    var currentSection: TestSection? {
        guard currentSectionIndex < sections.count else { return nil }
        return sections[currentSectionIndex]
    }
    
    var currentQuestion: Question? {
        guard let section = currentSection,
              currentQuestionIndex < section.questions.count else { return nil }
        return section.questions[currentQuestionIndex]
    }
    
    var totalQuestions: Int {
        sections.reduce(0) { $0 + shownQuestionCount(in: $1) }
    }

    /// Whether `question` is asked given the answers so far. A conditional question counts as asked
    /// until the question it depends on is answered.
    func isShown(_ question: Question) -> Bool {
        guard let condition = question.showIf,
              let answer = answers.last(where: { $0.questionId == condition.questionId }),
              case .option(let option) = answer.answerValue else { return true }
        return option.id == condition.optionId
    }

    func shownQuestionCount(in section: TestSection) -> Int {
        section.questions.filter(isShown).count
    }

    /// Index of the first asked question in `section` at or after `start`, or nil if there is none.
    private func firstShownQuestionIndex(in section: TestSection, from start: Int) -> Int? {
        section.questions.indices.dropFirst(start).first { isShown(section.questions[$0]) }
    }

    /// Index of the last asked question in `section` before `end`.
    private func lastShownQuestionIndex(in section: TestSection, before end: Int) -> Int {
        section.questions.indices.prefix(end).last { isShown(section.questions[$0]) } ?? 0
    }
    
    var answeredQuestions: Int {
        answers.count
    }
    
    var overallProgress: Double {
        guard totalQuestions > 0 else { return 0 }
        return Double(answeredQuestions) / Double(totalQuestions)
    }
    
    var isLastQuestion: Bool {
        guard let section = currentSection else { return true }
        let isLastInSection = firstShownQuestionIndex(in: section, from: currentQuestionIndex + 1) == nil
        let isLastSection = currentSectionIndex >= sections.count - 1
        return isLastInSection && isLastSection
    }
    
    enum EmotionTextStatus: Equatable {
        case tooShort
        case tooLong
        /// The pipeline would read the text as another language than the app's.
        case wrongLanguage
        case valid
    }

    var emotionTextStatus: EmotionTextStatus {
        let text = emotionText.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.count < PredictionRequest.textLengthRange.lowerBound { return .tooShort }
        if text.count > PredictionRequest.textLengthRange.upperBound { return .tooLong }
        if PipelineLanguage.detect(text) != localization.currentLanguage.pipelineLanguage { return .wrongLanguage }
        return .valid
    }

    /// Localization key of the warning under the emotion text, or nil when there is nothing to say.
    /// `emotion_too_long` takes the maximum length as `%d`.
    var emotionTextWarningKey: String? {
        switch emotionTextStatus {
        case .wrongLanguage: return "emotion_wrong_language"
        case .tooLong: return "emotion_too_long"
        case .tooShort, .valid: return nil
        }
    }

    var canProceedEmotion: Bool {
        emotionTextStatus == .valid
    }
    
    var canProceedQuestion: Bool {
        guard let section = currentSection else { return false }
        
        if section.displayMode == .allAtOnce {
            // All questions in the section must be answered
            return section.questions.allSatisfy { q in gridAnswers[q.id] != nil }
        }
        
        guard let q = currentQuestion else { return false }
        switch q.type {
        case .singleChoice:
            return selectedOptionId != nil
        case .scale:
            return true
        case .freeText:
            return q.isOptional || !freeTextAnswer.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        case .integer(let range):
            return integerAnswer(in: range) != nil
        }
    }

    /// The typed number for an `.integer` question, or nil if it is not a whole number in `range`.
    func integerAnswer(in range: ClosedRange<Int>) -> Int? {
        if range == PredictionRequestBuilder.ageRange {
            return PredictionRequestBuilder.parseAge(freeTextAnswer)
        }
        let trimmed = freeTextAnswer.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let value = Int(trimmed), range.contains(value) else { return nil }
        return value
    }
    
    
    func goToScreen(_ screen: AppScreen) {
        withAnimation(.easeInOut(duration: 0.4)) {
            currentScreen = screen
        }
    }
    
    /// Only on the first screen, before the assessment starts.
    func setConsent(_ given: Bool) {
        guard currentScreen == .emotionInput, answers.isEmpty else { return }
        consentedAt = given ? (consentedAt ?? now()) : nil
        scheduleSave()
    }

    func submitEmotionAndProceed() {
        guard canProceedEmotion, isPreTestComplete else { return }
        localization.lock()
        goToScreen(.questionnaire)
        scheduleSave()
        // The questionnaire takes minutes; wake the Space now.
        prewarmService()
    }

    /// Pings the Space in the background. Call at launch; safe to call repeatedly.
    func prewarmService() {
        let service = self.service
        Task { await service.prewarm() }
    }
    
    func selectOption(_ optionId: Int) {
        withAnimation(.easeInOut(duration: 0.2)) {
            selectedOptionId = optionId
        }
    }
    
    func selectGridOption(questionId: Int, optionId: Int) {
        withAnimation(.easeInOut(duration: 0.2)) {
            gridAnswers[questionId] = optionId
        }
    }
    
    func nextQuestion() {
        guard let section = currentSection else { return }
        
        if section.displayMode == .allAtOnce {
            // Save all grid answers at once
            for question in section.questions {
                if let optId = gridAnswers[question.id],
                   let opt = question.options?.first(where: { $0.id == optId }) {
                    answers.append(UserAnswer(sectionId: section.id, questionId: question.id, answerValue: .option(opt)))
                }
            }
            gridAnswers = [:]
            
            withAnimation(.easeInOut(duration: 0.35)) {
                if currentSectionIndex < sections.count - 1 {
                    currentSectionIndex += 1
                    currentQuestionIndex = 0
                } else {
                    goToScreen(.loading)
                    Task { await submitForAnalysis() }
                }
            }
            scheduleSave()
            return
        }
        
        guard let question = currentQuestion else { return }
        
        let answerVal: AnswerValue
        switch question.type {
        case .singleChoice:
            guard let optionId = selectedOptionId,
                  let selectedOpt = question.options?.first(where: { $0.id == optionId }) else { return }
            answerVal = .option(selectedOpt)
        case .scale(_):
            answerVal = .scale(scaleValue)
        case .freeText:
            answerVal = .text(freeTextAnswer.trimmingCharacters(in: .whitespacesAndNewlines))
        case .integer(let range):
            guard let value = integerAnswer(in: range) else { return }
            answerVal = .text(String(value))
        }
        
        // Save the answer
        let answer = UserAnswer(
            sectionId: section.id,
            questionId: question.id,
            answerValue: answerVal
        )
        answers.append(answer)
        
        // Reset selection
        selectedOptionId = nil
        scaleValue = 5
        freeTextAnswer = ""
        
        // Advance to the next asked question or section
        withAnimation(.easeInOut(duration: 0.35)) {
            if let next = firstShownQuestionIndex(in: section, from: currentQuestionIndex + 1) {
                currentQuestionIndex = next
            } else if currentSectionIndex < sections.count - 1 {
                currentSectionIndex += 1
                currentQuestionIndex = 0
            } else {
                // All questions answered — go to loading / API
                goToScreen(.loading)
                Task {
                    await submitForAnalysis()
                }
            }
        }
        scheduleSave()
    }
    
    // MARK: - API Submission
    
    func previousQuestion() {
        if currentSectionIndex == 0 && currentQuestionIndex == 0 { return }
        
        let prevSection: TestSection
        if currentQuestionIndex > 0 || (currentSection?.displayMode == .allAtOnce) {
            // Going back from an allAtOnce section or within a section
            if currentSection?.displayMode == .allAtOnce {
                // Remove any grid answers for this section
                gridAnswers = [:]
                if currentSectionIndex > 0 {
                    currentSectionIndex -= 1
                    prevSection = sections[currentSectionIndex]
                    if prevSection.displayMode == .allAtOnce {
                        // Remove all answers for the previous allAtOnce section
                        answers.removeAll { $0.sectionId == prevSection.id }
                    } else {
                        currentQuestionIndex = lastShownQuestionIndex(in: prevSection, before: prevSection.questions.count)
                        if !answers.isEmpty { answers.removeLast() }
                    }
                }
            } else if let section = currentSection {
                currentQuestionIndex = lastShownQuestionIndex(in: section, before: currentQuestionIndex)
                if !answers.isEmpty { answers.removeLast() }
            }
        } else if currentSectionIndex > 0 {
            currentSectionIndex -= 1
            prevSection = sections[currentSectionIndex]
            if prevSection.displayMode == .allAtOnce {
                answers.removeAll { $0.sectionId == prevSection.id }
                currentQuestionIndex = 0
            } else {
                currentQuestionIndex = lastShownQuestionIndex(in: prevSection, before: prevSection.questions.count)
                if !answers.isEmpty { answers.removeLast() }
            }
        }
        
        selectedOptionId = nil
        scaleValue = 5
        freeTextAnswer = ""
        scheduleSave()
    }
    
    func generateCSV() -> String {
        CSVBuilder.build(
            sections: sections,
            answers: answers,
            prediction: prediction,
            request: submittedRequest,
            elevatedRisk: elevatedRisk,
            preTest: preTest,
            postTest: postTest,
            preSelfEsteem: preSelfEsteem,
            postSelfEsteem: postSelfEsteem,
            string: localization.localizedString
        )
    }

    // MARK: - Analysis

    /// Sends the answers to the pipeline and shows the result screen. The service retries while the Space wakes up.
    /// When the model still cannot be reached, the result shows backup messages chosen from the questionnaires.
    /// On any other failure the user stays on the loading screen with a retry option.
    func submitForAnalysis() async {
        guard !analysisPhase.isInProgress else { return }
        prediction = nil
        submittedRequest = nil
        // The answers stay saved, so the participant can send them tomorrow.
        refreshDailyLimit()
        guard analysesLeftToday > 0 else {
            analysisPhase = .failed(.dailyLimitReached)
            return
        }

        let request: PredictionRequest
        do {
            request = try PredictionRequestBuilder.build(emotionText: emotionText, answers: answers)
            try request.validate()
        } catch {
            fail(.unexpected, raw: error)
            return
        }

        analysisPhase = .connecting
        let service = self.service
        let task = Task { [weak self] in
            try await service.predict(request) { progress in
                self?.apply(progress)
            }
        }
        analysisTask = task

        do {
            let response = try await task.value
            guard !task.isCancelled else { return }
            analysisTask = nil
            showResult(response, for: request)
        } catch is CancellationError {
            analysisPhase = .idle
        } catch let error as MotivBotAPIError {
            // A restart cancelled this analysis while the error was on its way.
            guard !task.isCancelled else { return }
            analysisTask = nil
            if let reason = error.backupReason {
                #if DEBUG
                debugLastError = error
                #endif
                showResult(backupPrediction(for: request, reason: reason), for: request)
            } else {
                fail(error.analysisError, raw: error)
            }
        } catch {
            analysisTask = nil
            fail(.unexpected, raw: error)
        }
    }

    private func backupPrediction(for request: PredictionRequest, reason: BackupReason) -> PredictionResponse {
        let group = BackupMessages.group(
            selfHarmItem: request.selfHarmItem,
            phq9Total: request.phq9Score,
            gad7Total: ResultRecord.gad7Total(answers) ?? 0,
            rsesTotal: request.rsesScore
        )
        return BackupMessages.prediction(for: group, language: localization.currentLanguage, reason: reason)
    }

    private func apply(_ progress: PredictionProgress) {
        guard analysisPhase.isInProgress else { return }
        switch progress {
        case .connecting: analysisPhase = .connecting
        case .wakingUp: analysisPhase = .modelWakingUp
        case .analysing: analysisPhase = .analysing
        }
    }

    private func fail(_ error: AnalysisError, raw: Error) {
        #if DEBUG
        debugLastError = raw
        #endif
        analysisPhase = .failed(error)
    }

    private func showResult(_ response: PredictionResponse, for request: PredictionRequest) {
        submittedRequest = request
        prediction = response
        let date = now()
        resultDate = date
        elevatedRisk = Self.isElevatedRisk(response, request: request)
        // Lowercase like the Android app's.
        let id = UUID().uuidString.lowercased()
        sessionId = id
        recordAnalysis(at: date)
        saveCSV()
        analysisPhase = .idle

        saveTask?.cancel()
        store.deleteSession()
        store.saveResult(SavedResult(
            language: localization.currentLanguage,
            completedAt: date,
            prediction: response,
            elevatedRisk: elevatedRisk,
            sessionId: id,
            consentedAt: consentedAt
        ))
        if hasConsented {
            uploader.enqueue(ResultRecord.result(
                sessionId: id,
                completedAt: date,
                request: request,
                prediction: response,
                answers: answers,
                preTest: preTest,
                preSelfEsteem: preSelfEsteem,
                language: localization.currentLanguage
            ))
        }
        goToScreen(.result)
    }

    private func saveCSV() {
        let tempURL = FileManager.default.temporaryDirectory.appendingPathComponent("SurveyAnswers.csv")
        do {
            try Data(generateCSV().utf8).write(to: tempURL, options: [.atomic, .completeFileProtection])
            csvFileURL = tempURL
        } catch {
            csvFileURL = nil
        }
    }

    // MARK: - Daily limit

    /// Counts the day again; call when the app returns to the foreground, as midnight may have passed.
    func refreshDailyLimit() {
        analysisTimes = DailyLimit.pruned(analysisTimes, now: now(), calendar: calendar())
        analysesLeftToday = DailyLimit.remainingToday(analysisTimes, now: now(), calendar: calendar())
    }

    private func recordAnalysis(at date: Date) {
        analysisTimes = DailyLimit.pruned(analysisTimes + [date], now: date, calendar: calendar())
        store.saveAnalysisTimes(analysisTimes)
        refreshDailyLimit()
    }

    /// Sends uploads that are still waiting. Call when the app returns to the foreground.
    func retryPendingUploads() {
        uploader.retryPending()
    }

    // MARK: - Save & resume

    /// Writes the pending save now. Call when the app leaves the foreground.
    func flushPendingSave() {
        guard saveTask != nil else { return }
        saveTask?.cancel()
        saveTask = nil
        saveSessionNow()
    }

    /// Restores the saved session: language (locked), text, answers and position.
    func continueSession() {
        guard let pending = pendingSession else { return }
        pendingSession = nil
        resumableSession = nil

        let session = pending.session
        sessionStartedAt = session.startedAt
        consentedAt = session.consentedAt
        preTest = session.preTest.sanitized()
        preSelfEsteem = session.preSelfEsteem.sanitized()
        isPreTestDone = isPreTestComplete
        localization.lock(to: session.language)
        emotionText = session.emotionText
        answers = pending.answers
        currentSectionIndex = session.sectionIndex
        currentQuestionIndex = session.questionIndex
        switch session.stage {
        case .emotionInput:
            currentScreen = .emotionInput
        case .questionnaire:
            currentScreen = .questionnaire
            prewarmService()
        case .analysis:
            currentScreen = .loading
            Task { await submitForAnalysis() }
        }
    }

    /// Discards the saved session and stays on the first screen.
    func startOver() {
        pendingSession = nil
        resumableSession = nil
        store.deleteSession()
        localization.unlock()
    }

    private func restoreSavedState() {
        if let session = store.loadSession() {
            let restored = session.answers.compactMap { UserAnswer($0, sections: sections) }
            let positionIsValid = sections.indices.contains(session.sectionIndex)
                && sections[session.sectionIndex].questions.indices.contains(session.questionIndex)
            // Without the current consent nobody continues, and past the emotion text the pre-test must be complete.
            let hasConsent = session.consentedAt != nil && session.consentVersion == SavedSession.currentConsentVersion
            let hasPreTest = session.stage == .emotionInput
                || (session.preTest.sanitized().isComplete && session.preSelfEsteem.sanitized().isComplete)
            if restored.count == session.answers.count, positionIsValid, hasConsent, hasPreTest {
                pendingSession = (session, restored)
                resumableSession = ResumableSession(
                    language: session.language,
                    startedAt: session.startedAt,
                    answeredQuestions: restored.count,
                    totalQuestions: totalQuestions
                )
                return
            }
            store.deleteSession()
        }

        if let result = store.loadResult() {
            localization.lock(to: result.language)
            prediction = result.prediction
            resultDate = result.completedAt
            elevatedRisk = result.elevatedRisk
            sessionId = result.sessionId
            consentedAt = result.consentedAt
            currentScreen = .result
        }
    }

    private func updateLanguageLock() {
        guard currentScreen == .emotionInput, answers.isEmpty, pendingSession == nil else { return }
        if emotionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            localization.unlock()
        } else {
            localization.lock()
        }
    }

    @ObservationIgnored private var sessionStartedAt: Date?

    private func scheduleSave() {
        guard pendingSession == nil, prediction == nil else { return }
        saveTask?.cancel()
        let delay = saveDelay
        saveTask = Task { [weak self] in
            try? await Task.sleep(for: delay)
            guard !Task.isCancelled else { return }
            self?.saveTask = nil
            self?.saveSessionNow()
        }
    }

    private func saveSessionNow() {
        guard pendingSession == nil, prediction == nil else { return }
        if emotionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && answers.isEmpty && preTest.isEmpty && preSelfEsteem.isEmpty {
            sessionStartedAt = nil
            store.deleteSession()
            return
        }
        let startedAt = sessionStartedAt ?? now()
        sessionStartedAt = startedAt

        let stage: SavedSession.Stage
        switch currentScreen {
        case .emotionInput: stage = .emotionInput
        case .questionnaire: stage = .questionnaire
        case .loading, .result: stage = .analysis
        }
        store.saveSession(SavedSession(
            language: localization.currentLanguage,
            emotionText: emotionText,
            answers: answers.map(\.saved),
            stage: stage,
            sectionIndex: currentSectionIndex,
            questionIndex: currentQuestionIndex,
            startedAt: startedAt,
            consentedAt: consentedAt,
            preTest: preTest,
            preSelfEsteem: preSelfEsteem
        ))
    }

    // MARK: - Messages

    func reactToMessage(_ index: Int, _ reaction: MessageReaction) {
        // Fixed while the post-test is open; going back to the messages opens them again.
        guard let prediction, prediction.messages.indices.contains(index), !isCompleted, !isTakingPostTest else { return }
        messageReactions[index] = reaction
    }

    func setMessageComment(_ text: String) {
        guard prediction != nil, !isCompleted, !isTakingPostTest else { return }
        messageComment = text.prefix(utf16Length: ResultRecord.maxCommentLength)
    }

    /// Leaves the messages for the post-test and uploads the likes and the comment. Coming back and continuing
    /// again uploads the new ones over the old.
    func continueToPostTest() {
        guard let prediction, !isCompleted, !isTakingPostTest else { return }
        isTakingPostTest = true
        guard let sessionId, hasConsented else { return }
        let comment = messageComment.trimmingCharacters(in: .whitespacesAndNewlines)
        uploader.enqueue(ResultRecord.reactions(
            sessionId: sessionId,
            messageReactions,
            messageCount: prediction.messages.count,
            comment: comment.isEmpty && !hasUploadedComment ? nil : comment
        ))
        hasUploadedComment = !comment.isEmpty
    }

    // MARK: - Pre-test and post-test

    func ratePreTest(_ dimension: SAMDimension, _ value: Int) {
        guard currentScreen == .emotionInput, !isPreTestDone else { return }
        preTest.rate(dimension, value)
        scheduleSave()
    }

    func ratePreSelfEsteem(_ item: SelfEsteemItem, _ value: Int) {
        guard currentScreen == .emotionInput, !isPreTestDone else { return }
        preSelfEsteem.rate(item, value)
        scheduleSave()
    }

    /// Moves on to the emotion text once every scale and item has an answer.
    func finishPreTest() {
        guard currentScreen == .emotionInput, isPreTestComplete else { return }
        isPreTestDone = true
        scheduleSave()
    }

    /// Back from the emotion text to the pre-test, which keeps its answers.
    func reopenPreTest() {
        guard currentScreen == .emotionInput else { return }
        isPreTestDone = false
    }

    func ratePostTest(_ dimension: SAMDimension, _ value: Int) {
        guard isTakingPostTest else { return }
        postTest.rate(dimension, value)
        saveCSV()
    }

    func ratePostSelfEsteem(_ item: SelfEsteemItem, _ value: Int) {
        guard isTakingPostTest else { return }
        postSelfEsteem.rate(item, value)
        saveCSV()
    }

    /// Back from the post-test to the messages.
    func leavePostTest() {
        isTakingPostTest = false
    }

    /// Completes the assessment and uploads the post-test.
    func finishPostTest() {
        guard isTakingPostTest, isPostTestComplete else { return }
        isTakingPostTest = false
        isCompleted = true
        guard let sessionId, hasConsented else { return }
        uploader.enqueue(ResultRecord.postTest(sessionId: sessionId, postTest, postSelfEsteem))
    }

    /// Cancels any analysis and deletes the saved session, the last result and the CSV. Unlocks the language and
    /// clears the consent, which the next participant gives again. Queued uploads are kept and still sent.
    func restartAssessment() {
        analysisTask?.cancel()
        analysisTask = nil
        saveTask?.cancel()
        saveTask = nil
        pendingSession = nil
        resumableSession = nil
        sessionStartedAt = nil
        store.deleteSession()
        store.deleteResult()
        if let csvFileURL {
            try? FileManager.default.removeItem(at: csvFileURL)
        }

        withAnimation(.easeInOut(duration: 0.4)) {
            currentScreen = .emotionInput
            emotionText = ""
            currentSectionIndex = 0
            currentQuestionIndex = 0
            selectedOptionId = nil
            scaleValue = 5
            freeTextAnswer = ""
            answers = []
            gridAnswers = [:]
            analysisPhase = .idle
            prediction = nil
            submittedRequest = nil
            resultDate = nil
            elevatedRisk = false
            sessionId = nil
            consentedAt = nil
            preTest = SAMAnswers()
            preSelfEsteem = SelfEsteemAnswers()
            isPreTestDone = false
            postTest = SAMAnswers()
            postSelfEsteem = SelfEsteemAnswers()
            isTakingPostTest = false
            messageReactions = [:]
            messageComment = ""
            messageDeckIndex = 0
            hasShownSwipeTip = false
            isCompleted = false
            showShareSheet = false
            csvFileURL = nil
        }
        hasUploadedComment = false
        refreshDailyLimit()
        localization.unlock()
    }
    
    // MARK: - Theme
    
    func toggleTheme() {
        withAnimation(.easeInOut(duration: 0.3)) {
            isDarkMode.toggle()
        }
    }
}

/// A saved, unfinished assessment the UI can offer to continue.
struct ResumableSession: Equatable {
    let language: AppLanguage
    let startedAt: Date
    let answeredQuestions: Int
    let totalQuestions: Int
}
