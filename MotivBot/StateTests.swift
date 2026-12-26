import Foundation

// The tests taken before the emotion text and again after the messages, and the daily limit.
// Port of Sam.kt, SelfEsteem.kt, StateTest.kt and DailyLimit.kt in the Android app; keep them in step.

/// Before the emotion text, or after the messages. The raw value names the sheet columns.
enum TestPhase: String {
    case pre
    case post
}

// MARK: - SAM

/// The three scales of the Self-Assessment Manikin (Bradley & Lang 1994), each from 1 to 9. A figure stands
/// at 1, 3, 5, 7 and 9; the even points lie between two figures.
enum SAMDimension: String, CaseIterable, Codable, Hashable {
    /// 1 = very unhappy, 9 = very happy.
    case valence
    /// 1 = very calm / sleepy, 9 = very excited.
    case arousal
    /// 1 = no control, 9 = complete control.
    case dominance

    static let scale = 1...9
    /// The points that have a figure.
    static let figureValues = [1, 3, 5, 7, 9]

    var titleKey: String { "sam_\(rawValue)_title" }
    var questionKey: String { "sam_\(rawValue)_question" }

    /// The label of the figure at an odd `value`; nil for the even points between two figures.
    func anchorKey(_ value: Int) -> String? {
        Self.figureValues.contains(value) ? "sam_\(rawValue)_\(value)" : nil
    }
}

/// One SAM test: a point from 1 to 9 on each scale, nil until chosen.
struct SAMAnswers: Codable, Equatable {
    private(set) var valence: Int?
    private(set) var arousal: Int?
    private(set) var dominance: Int?

    init(valence: Int? = nil, arousal: Int? = nil, dominance: Int? = nil) {
        self.valence = valence
        self.arousal = arousal
        self.dominance = dominance
    }

    subscript(dimension: SAMDimension) -> Int? {
        switch dimension {
        case .valence: return valence
        case .arousal: return arousal
        case .dominance: return dominance
        }
    }

    /// Values outside 1-9 are ignored.
    mutating func rate(_ dimension: SAMDimension, _ value: Int) {
        guard SAMDimension.scale.contains(value) else { return }
        switch dimension {
        case .valence: valence = value
        case .arousal: arousal = value
        case .dominance: dominance = value
        }
    }

    var isComplete: Bool { SAMDimension.allCases.allSatisfy { self[$0] != nil } }
    var isEmpty: Bool { SAMDimension.allCases.allSatisfy { self[$0] == nil } }

    /// Drops values outside 1-9, e.g. from a damaged session file.
    func sanitized() -> SAMAnswers {
        var clean = SAMAnswers()
        for dimension in SAMDimension.allCases {
            if let value = self[dimension] { clean.rate(dimension, value) }
        }
        return clean
    }
}

// MARK: - State self-esteem

/// The six items of the Brief State Self-Esteem Scale (BSSES-6), answered from 1 (strongly disagree) to
/// 7 (strongly agree). Only item 1 is worded positively; items 2 to 6 score 8 - answer, so a higher score
/// always means higher self-esteem.
enum SelfEsteemItem: Int, CaseIterable, Hashable {
    case pleasedWithAppearance = 1
    case frustratedAboutPerformance
    case worriedAboutOthers
    case feelUnattractive
    case notDoingWell
    case worriedAboutLookingFoolish

    static let scale = 1...7
    /// The points that have a label on the form: strongly disagree, neither, strongly agree.
    static let anchorValues = [1, 4, 7]

    /// 1 to 6, as on the paper form. It names the sheet columns.
    var number: Int { rawValue }
    var textKey: String { "sse_\(rawValue)" }
    var isReversed: Bool { self != .pleasedWithAppearance }

    func score(_ answer: Int) -> Int { isReversed ? Self.scale.upperBound + 1 - answer : answer }

    static func anchorKey(_ value: Int) -> String? {
        anchorValues.contains(value) ? "sse_scale_\(value)" : nil
    }
}

/// One BSSES-6 test: the answer (1 to 7, as tapped) to each item in order, nil until chosen.
struct SelfEsteemAnswers: Codable, Equatable {
    private(set) var items: [Int?]

    init(_ items: [Int?] = Array(repeating: nil, count: SelfEsteemItem.allCases.count)) {
        self.items = items
    }

    /// The answer as tapped, 1 to 7.
    subscript(item: SelfEsteemItem) -> Int? {
        items.indices.contains(item.number - 1) ? items[item.number - 1] : nil
    }

    /// The scored value, 1 to 7, with items 2 to 6 reversed; nil while unanswered.
    func score(_ item: SelfEsteemItem) -> Int? { self[item].map(item.score) }

    /// The sum of the six scores, 6 to 42; nil until every item is answered.
    var total: Int? {
        isComplete ? SelfEsteemItem.allCases.compactMap(score).reduce(0, +) : nil
    }

    /// Values outside 1-7 are ignored.
    mutating func rate(_ item: SelfEsteemItem, _ value: Int) {
        guard SelfEsteemItem.scale.contains(value) else { return }
        var values = sanitized().items
        values[item.number - 1] = value
        items = values
    }

    var isComplete: Bool { SelfEsteemItem.allCases.allSatisfy { self[$0].map(SelfEsteemItem.scale.contains) ?? false } }
    var isEmpty: Bool { SelfEsteemItem.allCases.allSatisfy { self[$0] == nil } }

    /// Six values, each 1-7 or nil: drops anything else, e.g. from a damaged session file.
    func sanitized() -> SelfEsteemAnswers {
        SelfEsteemAnswers(SelfEsteemItem.allCases.map { item in
            self[item].flatMap { SelfEsteemItem.scale.contains($0) ? $0 : nil }
        })
    }
}

/// One page of the test: the three SAM scales, then the six state self-esteem items.
enum StateTestStep: Hashable {
    case sam(SAMDimension)
    case selfEsteem(SelfEsteemItem)

    /// Every page, in the order they are shown.
    static let all: [StateTestStep] = SAMDimension.allCases.map(StateTestStep.sam) + SelfEsteemItem.allCases.map(StateTestStep.selfEsteem)

    var isSelfEsteem: Bool {
        if case .selfEsteem = self { return true }
        return false
    }
}

// MARK: - Daily limit

/// How many analyses one participant (this phone) may run a day. The count starts again at midnight on the
/// phone's clock. Only analyses that reached a result count, also one with backup messages; a failed one does not.
/// The count is kept on the phone, so reinstalling the app or changing the phone's date resets it.
enum DailyLimit {
    static let analysesPerDay = 3

    static func remainingToday(_ analysedAt: [Date], now: Date, calendar: Calendar) -> Int {
        max(analysesPerDay - analysedAt.filter { calendar.isDate($0, inSameDayAs: now) }.count, 0)
    }

    /// The times that can still count: today's, and later ones (from a clock that was set back).
    static func pruned(_ analysedAt: [Date], now: Date, calendar: Calendar) -> [Date] {
        let today = calendar.startOfDay(for: now)
        return analysedAt.filter { $0 >= today }
    }
}
