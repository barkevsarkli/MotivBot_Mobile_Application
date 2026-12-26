import Foundation
import Testing
@testable import MotivBot

// The study features shared with the Android app: consent, pre-test and post-test, message reactions, uploads,
// the daily limit and the backup messages.

/// The repository folder. The simulator can read the Mac's files, so the tests compare with the shared fixtures.
private let repository = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()

/// Keeps what the view model uploads.
@MainActor
private final class RecordingUploader: ResultUploading {
    private(set) var records: [ResultRecord.Row] = []
    private(set) var retryCount = 0

    func enqueue(_ record: ResultRecord.Row) { records.append(record) }
    func retryPending() { retryCount += 1 }
}

@MainActor
private final class Clock {
    var date: Date
    init(_ date: Date) { self.date = date }
}

private let utc: Calendar = {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(identifier: "UTC")!
    return calendar
}()

private let noon = Date(timeIntervalSince1970: 1_795_003_200) // 2026-11-18 12:00 UTC

@MainActor
private func makeViewModel(
    _ service: StubService,
    store: SessionStoring? = nil,
    uploader: ResultUploading? = nil,
    clock: Clock? = nil,
    consent: Bool = true,
    phq9: [Int] = Fixture.phq9
) -> WellBeingViewModel {
    let viewModel = WellBeingViewModel(
        service: service,
        store: store ?? InMemorySessionStore(),
        now: { clock?.date ?? noon },
        uploader: uploader,
        calendar: { utc }
    )
    viewModel.setConsent(consent)
    viewModel.completePreTest()
    viewModel.emotionText = "Herkes beni sinirlendiriyor, artık tahammülüm kalmadı"
    viewModel.submitEmotionAndProceed()
    viewModel.answers = Fixture.answers(phq9: phq9)
    return viewModel
}

// MARK: - Scales

@MainActor
struct StateTestTests {

    @Test func selfEsteemReversesItemsTwoToSix() {
        #expect(SelfEsteemItem.allCases.map { Fixture.preSelfEsteem.score($0) } == [6, 3, 2, 5, 4, 1])
        #expect(Fixture.preSelfEsteem.total == 21)
        #expect(Fixture.postSelfEsteem.total == 33)
        #expect(SelfEsteemAnswers([1, 7, 7, 7, 7, 7]).total == 6)
        #expect(SelfEsteemAnswers([7, 1, 1, 1, 1, 1]).total == 42)
        #expect(SelfEsteemAnswers([7, 1, 1, 1, 1, nil]).total == nil)
    }

    @Test func outOfRangeAnswersAreIgnored() {
        var sam = SAMAnswers()
        sam.rate(.valence, 0)
        sam.rate(.arousal, 10)
        #expect(sam.isEmpty)
        #expect(SAMAnswers(valence: 12, arousal: 5).sanitized() == SAMAnswers(arousal: 5))

        var items = SelfEsteemAnswers()
        items.rate(.feelUnattractive, 8)
        #expect(items.isEmpty)
        #expect(SelfEsteemAnswers([9, 2]).sanitized().items == [nil, 2, nil, nil, nil, nil])
    }

    @Test func pagesAreThreeScalesThenSixItems() {
        #expect(StateTestStep.all.count == 9)
        #expect(StateTestStep.all.prefix(3).allSatisfy { !$0.isSelfEsteem })
    }

    @Test func emotionTextNeedsACompletePreTest() {
        let viewModel = WellBeingViewModel(service: StubService(.failure(.decoding)), store: InMemorySessionStore())
        viewModel.ratePreTest(.valence, 5)
        viewModel.finishPreTest()
        #expect(!viewModel.isPreTestDone)
        viewModel.emotionText = "Bugün kendimi çok yorgun hissediyorum."
        viewModel.submitEmotionAndProceed()
        #expect(viewModel.currentScreen == .emotionInput)

        viewModel.completePreTest()
        #expect(viewModel.isPreTestDone)
        viewModel.reopenPreTest()
        #expect(!viewModel.isPreTestDone)
        #expect(viewModel.preTest == Fixture.preTest)
    }

    @Test func everyKeyHasATextInBothLanguages() {
        var keys = SAMDimension.allCases.flatMap { dimension in
            [dimension.titleKey, dimension.questionKey] + SAMDimension.figureValues.compactMap(dimension.anchorKey)
        }
        keys += SelfEsteemItem.allCases.map(\.textKey) + SelfEsteemItem.anchorValues.compactMap(SelfEsteemItem.anchorKey)
        keys += ["sam_pre_title", "sam_pre_body", "sam_post_title", "sam_post_body", "sam_hint", "sam_no_selection",
                 "sse_title", "sse_body", "sse_hint", "consent_title", "consent_body", "consent_agree", "consent_required_hint",
                 "message_like", "message_dislike", "message_comment_title", "message_comment_hint",
                 "message_comment_placeholder", "continue_to_post_test", "complete_session", "backup_messages_note",
                 "loading_day_done_title", "loading_day_done_subtitle", "error_daily_quota", "support_title", "support_body"]
        let localization = LocalizationManager()
        for language in AppLanguage.allCases {
            localization.setLanguage(language)
            for key in keys {
                #expect(localization.localizedString(key) != key, "\(language.rawValue): \(key)")
            }
            for text in [localization.localizedString("welcome_daily_allowance", 3, 2), localization.localizedString("error_daily_limit", 3),
                         localization.localizedString("welcome_daily_limit_reached", 3), localization.localizedString("sam_between", "a", "b")] {
                #expect(!text.contains("%"))
            }
        }
    }
}

// MARK: - Uploads

@MainActor
struct ResultUploadTests {

    /// The iOS records must equal the ones the Android app sends and the sheet script is tested with.
    @Test func recordsMatchTheSharedFixture() throws {
        let file = repository.appendingPathComponent("google-sheets/test/app-records.json")
        let expected = try JSONDecoder().decode([String: ResultRecord.Row].self, from: Data(contentsOf: file))
        let id = "3f2b8c1e-9a4d-4e6b-8c2a-1d5e7f9a0b3c"
        let request = PredictionRequest(text: "Bugün çok yorgun ve endişeli hissediyorum.", age: 25, gender: .female,
                                        phq9Items: Fixture.phq9, rsesItems: Fixture.rses)
        func result(_ prediction: PredictionResponse) throws -> ResultRecord.Row {
            let row = ResultRecord.result(
                sessionId: id, completedAt: Date(timeIntervalSince1970: 1_795_000_000.123), request: request,
                prediction: prediction, answers: Fixture.answers(), preTest: Fixture.preTest,
                preSelfEsteem: Fixture.preSelfEsteem, language: .turkish
            )
            return try JSONDecoder().decode(ResultRecord.Row.self, from: JSONEncoder().encode(row))
        }
        let backup = PredictionResponse(
            emotions: [:],
            messages: [.init(text: "Küçük mutluluklar da gerçektir.", category: "Cognitive Reframing", score: nil, author: nil)],
            backupReason: .offline
        )

        expectEqual(try result(Fixture.response()), expected["result"])
        expectEqual(try result(backup), expected["backupResult"])
        expectEqual(ResultRecord.reactions(sessionId: id, [0: .like, 2: .dislike], messageCount: 3, comment: "İlk söz bana iyi geldi."),
                    expected["reactions"])
        expectEqual(ResultRecord.postTest(sessionId: id, Fixture.postTest, Fixture.postSelfEsteem), expected["postTest"])
    }

    private func expectEqual(_ row: ResultRecord.Row, _ expected: ResultRecord.Row?) {
        for key in Set(row.keys).union(expected?.keys.map { $0 } ?? []) {
            #expect(row[key] == expected?[key], "\(key)")
        }
    }

    @Test func valuesTheSheetWouldRefuseAreLeftOut() throws {
        let request = PredictionRequest(text: String(repeating: "a", count: 6000), age: 25, gender: .unspecified,
                                        phq9Items: Fixture.phq9, rsesItems: Fixture.rses)
        let row = ResultRecord.result(
            sessionId: "x", completedAt: noon, request: request,
            prediction: PredictionResponse(emotions: ["Anxiety_Fear_Worry": 1.2, "Positive_Affect": .nan], messages: [
                .init(text: String(repeating: "😀", count: 1500), category: "c", score: 1e9, author: nil),
            ]),
            answers: [], preTest: SAMAnswers(), preSelfEsteem: SelfEsteemAnswers(), language: .persian
        )
        #expect(row["Anxiety_Fear_Worry"] == .null)
        #expect(row["Anxiety_Fear_Worry_level"] == .null)
        #expect(row["Positive_Affect"] == .null)
        #expect(row["message_1_relevance"] == .null)
        #expect(row["gad7_total"] == .null)
        #expect(row["message_1"] == .string(String(repeating: "😀", count: 1000)))
        #expect(row["emotion_text"] == .string(String(repeating: "a", count: 5000)))
        #expect(row["gender"] == .string("Not specified"))
        _ = try JSONEncoder().encode(row)
        // Never half of an emoji.
        #expect("a😀".prefix(utf16Length: 2) == "a")
    }

    @Test func sessionUploadsThreeRecordsWithOneId() async throws {
        let uploader = RecordingUploader()
        let viewModel = makeViewModel(StubService(.success(try Fixture.response())), uploader: uploader)
        #expect(uploader.retryCount == 1)

        await viewModel.submitForAnalysis()
        #expect(uploader.records.count == 1)
        viewModel.reactToMessage(0, .like)
        viewModel.reactToMessage(2, .dislike)
        viewModel.reactToMessage(3, .like)
        viewModel.setMessageComment("  İyi geldi \n")
        viewModel.continueToPostTest()
        #expect(viewModel.isTakingPostTest)
        // Locked while the post-test is open.
        viewModel.reactToMessage(1, .like)
        viewModel.setMessageComment("x")

        viewModel.finishPostTest()
        #expect(!viewModel.isCompleted)
        viewModel.completePostTest()
        #expect(viewModel.isCompleted)

        #expect(uploader.records.count == 3)
        let id = try #require(viewModel.sessionId)
        #expect(uploader.records.allSatisfy { $0["session_id"] == .string(id) })
        #expect(uploader.records[0]["message_source"] == .string("model"))
        #expect(uploader.records[1]["message_1_feedback"] == .string("like"))
        #expect(uploader.records[1]["message_2_feedback"] == .null)
        #expect(uploader.records[1]["message_3_feedback"] == .string("dislike"))
        #expect(uploader.records[1]["message_comment"] == .string("İyi geldi"))
        #expect(uploader.records[2]["sse_post_total"] == .int(33))
    }

    @Test func deletedCommentIsClearedInTheSheet() async throws {
        let uploader = RecordingUploader()
        let viewModel = makeViewModel(StubService(.success(try Fixture.response())), uploader: uploader)
        await viewModel.submitForAnalysis()
        viewModel.continueToPostTest()
        viewModel.leavePostTest()
        viewModel.setMessageComment("a")
        viewModel.continueToPostTest()
        viewModel.leavePostTest()
        viewModel.setMessageComment("")
        viewModel.continueToPostTest()
        #expect(uploader.records.dropFirst().map { $0["message_comment"] } == [.null, .string("a"), .string("")])
    }

    @Test func nothingIsUploadedWithoutConsent() async throws {
        let uploader = RecordingUploader()
        let viewModel = makeViewModel(StubService(.success(try Fixture.response())), uploader: uploader, consent: false)
        await viewModel.submitForAnalysis()
        viewModel.continueToPostTest()
        viewModel.completePostTest()
        #expect(viewModel.isCompleted)
        #expect(uploader.records.isEmpty)
    }

    @Test func postTestAfterRelaunchKeepsTheRow() async throws {
        let store = InMemorySessionStore()
        let first = makeViewModel(StubService(.success(try Fixture.response())), store: store)
        await first.submitForAnalysis()

        let uploader = RecordingUploader()
        let relaunched = WellBeingViewModel(service: StubService(.failure(.decoding)), store: store, uploader: uploader)
        relaunched.continueToPostTest()
        relaunched.completePostTest()
        #expect(uploader.records.count == 2)
        #expect(uploader.records.last?["session_id"] == .string(try #require(first.sessionId)))

        relaunched.restartAssessment()
        #expect(!relaunched.hasConsented)
        #expect(relaunched.sessionId == nil)
        #expect(relaunched.preTest.isEmpty && relaunched.postSelfEsteem.isEmpty)
    }

    // MARK: Queue

    private final class SheetTransport: HTTPTransport {
        var replies: [(Int, String)]
        private(set) var bodies: [Data] = []
        init(_ replies: (Int, String)...) { self.replies = replies }

        func data(for request: URLRequest) async throws -> (Data, HTTPURLResponse) {
            bodies.append(request.httpBody ?? Data())
            let (code, text) = replies.count > 1 ? replies.removeFirst() : replies[0]
            guard code > 0 else { throw URLError(.notConnectedToInternet) }
            return (Data(text.utf8), HTTPURLResponse(url: request.url!, statusCode: code, httpVersion: nil, headerFields: nil)!)
        }

        func lines(for request: URLRequest) async throws -> (HTTPURLResponse, any LineStream) { throw URLError(.unsupportedURL) }
    }

    private func makeUploader(_ transport: SheetTransport, _ directory: URL) -> FileResultUploader {
        FileResultUploader(
            directory: directory,
            client: ResultSheetClient(url: URL(string: "https://example.test/exec")!, token: "secret", transport: transport),
            retryDelays: [.milliseconds(5)]
        )
    }

    private func temporaryDirectory() -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
    }

    private func files(_ directory: URL) -> Int {
        (try? FileManager.default.contentsOfDirectory(atPath: directory.path).count) ?? 0
    }

    private func wait(until condition: () -> Bool) async {
        for _ in 0..<400 where !condition() { try? await Task.sleep(for: .milliseconds(5)) }
    }

    @Test func storedRowLeavesTheQueue() async throws {
        let transport = SheetTransport((0, ""), (200, #"{"ok":true}"#))
        let directory = temporaryDirectory()
        makeUploader(transport, directory).enqueue(["session_id": .string("a"), "age": .null])
        #expect(files(directory) == 1)
        await wait { files(directory) == 0 }
        #expect(files(directory) == 0)
        #expect(transport.bodies.count == 2)
        let body = try #require(try JSONSerialization.jsonObject(with: transport.bodies[1]) as? NSDictionary)
        #expect(body == ["token": "secret", "record": ["session_id": "a", "age": NSNull()]] as NSDictionary)
    }

    /// A refused row and one that found no connection both wait for the next launch.
    @Test(arguments: [(200, #"{"ok":false,"error":"token"}"#, 1), (0, "", 2), (200, "<html>", 2), (500, "", 2)])
    func failedRowIsSentAgainAtTheNextLaunch(code: Int, reply: String, attempts: Int) async {
        let transport = SheetTransport((code, reply))
        let directory = temporaryDirectory()
        makeUploader(transport, directory).enqueue(["session_id": .string("a")])
        await wait { transport.bodies.count == attempts }
        try? await Task.sleep(for: .milliseconds(50))
        #expect(transport.bodies.count == attempts)
        #expect(files(directory) == 1)

        let next = SheetTransport((200, #"{"ok":true}"#))
        let uploader = makeUploader(next, directory)
        uploader.retryPending()
        uploader.retryPending()
        await wait { files(directory) == 0 }
        #expect(files(directory) == 0)
        #expect(next.bodies.count == 1)
    }
}

// MARK: - Consent and saved sessions

@MainActor
struct ConsentTests {

    private func session(_ change: (inout SavedSession) -> Void) -> SavedSession {
        var session = SavedSession(
            language: .turkish, emotionText: "Bugün kendimi çok yorgun hissediyorum.",
            answers: [SavedAnswer(sectionId: 1, questionId: 1, value: .text("30"))],
            stage: .questionnaire, sectionIndex: 0, questionIndex: 1, startedAt: noon,
            consentedAt: noon, preTest: Fixture.preTest, preSelfEsteem: Fixture.preSelfEsteem
        )
        change(&session)
        return session
    }

    private func canResume(_ session: SavedSession) -> Bool {
        let store = InMemorySessionStore()
        store.session = session
        return WellBeingViewModel(service: StubService(.failure(.decoding)), store: store).resumableSession != nil
    }

    @Test func sessionsWithoutConsentOrPreTestStartOver() {
        #expect(canResume(session { _ in }))
        #expect(!canResume(session { $0.consentedAt = nil }))
        #expect(!canResume(session { $0.consentVersion = 1 }))
        #expect(!canResume(session { $0.preTest = SAMAnswers(valence: 3) }))
        #expect(!canResume(session { $0.preSelfEsteem = SelfEsteemAnswers() }))
    }

    @Test func unfinishedPreTestIsKept() {
        let store = InMemorySessionStore()
        let first = WellBeingViewModel(service: StubService(.failure(.decoding)), store: store)
        first.setConsent(true)
        first.ratePreTest(.valence, 5)
        first.flushPendingSave()

        let relaunched = WellBeingViewModel(service: StubService(.failure(.decoding)), store: store)
        #expect(relaunched.resumableSession != nil)
        relaunched.continueSession()
        #expect(relaunched.preTest == SAMAnswers(valence: 5))
        #expect(!relaunched.isPreTestDone)
        #expect(relaunched.hasConsented)
    }

    /// Files written by version 1.0 of the app.
    @Test func filesOfTheOldVersionAreHandled() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let date = noon.timeIntervalSinceReferenceDate
        try Data(#"{"version":1,"language":"tr","emotionText":"","answers":[],"stage":"emotionInput","sectionIndex":0,"questionIndex":0,"startedAt":\#(date)}"#.utf8)
            .write(to: directory.appendingPathComponent("session.json"))
        try Data(#"{"version":1,"language":"tr","completedAt":\#(date),"prediction":\#(Fixture.structuredJSON),"elevatedRisk":true}"#.utf8)
            .write(to: directory.appendingPathComponent("result.json"))
        let store = FileSessionStore(directory: directory, now: { noon })

        #expect(store.loadSession() == nil)
        let result = try #require(store.loadResult())
        #expect(result.sessionId == nil && result.consentedAt == nil)
        #expect(result.prediction.messages.count == 3)
        #expect(result.prediction.backupReason == nil)
    }
}

// MARK: - Daily limit

@MainActor
struct DailyLimitTests {

    @Test func fourthAnalysisWaitsForTomorrow() async throws {
        let store = InMemorySessionStore()
        let clock = Clock(noon)
        let service = StubService(.success(try Fixture.response()))
        for left in [2, 1, 0] {
            let viewModel = makeViewModel(service, store: store, clock: clock)
            await viewModel.submitForAnalysis()
            #expect(viewModel.analysesLeftToday == left)
            viewModel.restartAssessment()
        }

        let viewModel = makeViewModel(service, store: store, clock: clock)
        await viewModel.submitForAnalysis()
        #expect(viewModel.analysisPhase == .failed(.dailyLimitReached))
        #expect(service.sentRequests.count == 3)

        clock.date = noon.addingTimeInterval(12 * 3600)
        viewModel.refreshDailyLimit()
        #expect(viewModel.analysesLeftToday == 3)
        await viewModel.submitForAnalysis()
        #expect(viewModel.currentScreen == .result)
        #expect(store.analysisTimes == [clock.date])
    }

    @Test func failedAnalysisDoesNotCountButBackupDoes() async {
        let failed = makeViewModel(StubService(.failure(.decoding)))
        await failed.submitForAnalysis()
        #expect(failed.analysesLeftToday == 3)

        let backup = makeViewModel(StubService(.failure(.offline)))
        await backup.submitForAnalysis()
        #expect(backup.analysesLeftToday == 2)
    }

    @Test func fileStoreKeepsTheTimes() {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let store = FileSessionStore(directory: directory)
        #expect(store.loadAnalysisTimes().isEmpty)
        store.saveAnalysisTimes([noon])
        store.deleteSession()
        store.deleteResult()
        #expect(store.loadAnalysisTimes() == [noon])
    }
}

// MARK: - Backup messages

@MainActor
struct BackupMessagesTests {

    /// `docs/backup-messages.md` is generated from the Android app's texts.
    @Test func textsMatchTheAndroidApp() throws {
        let document = try String(contentsOf: repository.appendingPathComponent("docs/backup-messages.md"), encoding: .utf8)
        var rows: [BackupMessages.Text] = []
        for line in document.split(separator: "\n") {
            let cells: [String] = line.split(separator: "|").map { $0.trimmingCharacters(in: .whitespaces) }
            guard cells.count == 3, Int(cells[0]) != nil else { continue }
            rows.append(BackupMessages.Text(turkish: cells[1], persian: cells[2]))
        }
        let texts = BackupMessages.Group.allCases.flatMap { BackupMessages.texts[$0]!.flatMap(\.options) }
        #expect(texts.count == 75)
        #expect(rows == texts)
    }

    @Test func groupFollowsTheFirstRuleThatApplies() {
        func group(_ harm: Int, _ phq9: Int, _ gad7: Int, _ rses: Int) -> BackupMessages.Group {
            BackupMessages.group(selfHarmItem: harm, phq9Total: phq9, gad7Total: gad7, rsesTotal: rses)
        }
        #expect(group(1, 27, 21, 0) == .safety)
        #expect(group(0, 10, 21, 0) == .lowMood)
        #expect(group(0, 9, 10, 0) == .anxiety)
        #expect(group(0, 9, 9, 14) == .lowSelfEsteem)
        #expect(group(0, 9, 9, 15) == .doingWell)
    }

    @Test(arguments: [
        (MotivBotAPIError.offline, BackupReason.offline), (.network(.timedOut), .network),
        (.spaceStarting, .serviceStarting), (.deadlineExceeded, .serviceStarting), (.rateLimited, .serviceBusy),
        (.quotaExceeded, .quota), (.streamEnded, .serverError), (.http(500), .serverError),
    ])
    func unreachableModelShowsBackupMessages(error: MotivBotAPIError, reason: BackupReason) async throws {
        let uploader = RecordingUploader()
        let viewModel = makeViewModel(StubService(.failure(error)), uploader: uploader)
        await viewModel.submitForAnalysis()

        #expect(viewModel.currentScreen == .result)
        let prediction = try #require(viewModel.prediction)
        #expect(prediction.backupReason == reason)
        #expect(prediction.emotions.isEmpty)
        #expect(prediction.messages.map(\.category) == ["Emotional Validation", "Cognitive Reframing", "Action-Oriented Encouragement"])
        // The fixture's PHQ-9 total is 10.
        let lowMood = BackupMessages.texts[.lowMood]!.flatMap(\.options).map(\.turkish)
        #expect(prediction.messages.allSatisfy { lowMood.contains($0.text) && $0.score == nil })
        #expect(viewModel.elevatedRisk)
        #expect(viewModel.resultSummary?.dimensions.isEmpty == true)
        #expect(uploader.records.first?["backup_reason"] == .string(reason.rawValue))
        #expect(viewModel.generateCSV().contains("elevated_risk,true\nmessage_source,backup\nbackup_reason,\(reason.rawValue)\n"))
    }

    @Test func noSupportCardForBackupWithoutSignals() async {
        let viewModel = makeViewModel(StubService(.failure(.offline)), phq9: Array(repeating: 0, count: 9))
        await viewModel.submitForAnalysis()
        #expect(!viewModel.elevatedRisk)
    }
}

// MARK: - CSV

@MainActor
struct CSVBuilderTests {

    @Test func endsWithBothTests() async throws {
        let viewModel = makeViewModel(StubService(.success(try Fixture.response())))
        await viewModel.submitForAnalysis()
        viewModel.continueToPostTest()
        viewModel.completePostTest()

        let csv = try String(contentsOf: try #require(viewModel.csvFileURL), encoding: .utf8)
        #expect(csv.contains(",Before,After\nvalence,4,7\narousal,6,5\ndominance,3,6\n"))
        #expect(csv.contains("\nsse_1,6,6,7,7\nsse_2,5,3,3,5\n"))
        #expect(csv.hasSuffix("\nsse_total (6-42),,21,,33\n"))
        #expect(!csv.contains("message_source"))
    }

    @Test(arguments: [("=1+1", "'=1+1"), ("-a", "'-a"), ("a,b\r\nc\nd", "a;b c d"), ("", ""), ("a=b", "a=b")])
    func cellsCannotRunAsFormulas(text: String, expected: String) {
        #expect(CSVBuilder.cell(text) == expected)
    }
}
