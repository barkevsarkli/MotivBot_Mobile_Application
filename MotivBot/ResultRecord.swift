import Foundation

/// A cell of the study sheet.
enum JSONValue: Codable, Equatable {
    case null
    case int(Int)
    case double(Double)
    case string(String)

    init(_ value: Int?) { self = value.map(JSONValue.int) ?? .null }
    init(_ value: String?) { self = value.map(JSONValue.string) ?? .null }

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let value = try? container.decode(Int.self) {
            self = .int(value)
        } else if let value = try? container.decode(Double.self) {
            self = .double(value)
        } else {
            self = .string(try container.decode(String.self))
        }
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .null: try container.encodeNil()
        case .int(let value): try container.encode(value)
        case .double(let value): try container.encode(value)
        case .string(let value): try container.encode(value)
        }
    }
}

/// One assessment as a row of the study's Google Sheet. Port of ResultRecord.kt; both apps send the same
/// columns, which `google-sheets/test/app-records.json` pins down (see docs/google-sheets.md).
///
/// The result is uploaded when it is shown, the likes and the comment when the participant moves on to the
/// post-test, and the post-test when it completes the session. All three carry `session_id`, and the sheet
/// script merges them into one row. Null values only reserve a column.
///
/// The script refuses a whole record if one value is outside its range, so nothing from the pipeline is sent
/// unchecked. Lengths are in UTF-16 units, as the script counts them.
enum ResultRecord {
    typealias Row = [String: JSONValue]

    static let sessionIdKey = "session_id"

    /// The same limits as RULES in google-sheets/Code.gs.
    static let maxMessages = 50
    static let maxMessageLength = 2000
    static let maxCategoryLength = 100
    static let maxEmotionTextLength = 5000
    static let maxCommentLength = 2000
    static let maxMessageScore = 100.0

    /// Section C, the GAD-7 anxiety scale (qc_1 ... qc_7).
    static let gad7QuestionIds = Array(17...23)

    static func result(
        sessionId: String,
        completedAt: Date,
        request: PredictionRequest,
        prediction: PredictionResponse,
        answers: [UserAnswer],
        preTest: SAMAnswers,
        preSelfEsteem: SelfEsteemAnswers,
        language: AppLanguage
    ) -> Row {
        var row: Row = [
            sessionIdKey: .string(sessionId),
            "completed_at": .string(timestamp(completedAt)),
            "gender": .string(genderLabel(request.gender)),
            "age": .int(request.age),
            "emotion_text": .string(request.text.prefix(utf16Length: maxEmotionTextLength)),
            "phq9_total": .int(request.phq9Score),
            "attention_check": JSONValue(itemScore(PredictionRequestBuilder.attentionCheckQuestionId, in: answers)),
            "gad7_total": JSONValue(gad7Total(answers)),
            "rses_total": .int(request.rsesScore),
            // Backup messages have no model scores, so the estimates stay empty.
            "message_source": .string(prediction.backupReason == nil ? "model" : "backup"),
            "backup_reason": JSONValue(prediction.backupReason?.rawValue),
            "language": .string(language.rawValue),
        ]
        putSAM(.pre, preTest, into: &row)
        putSAM(.post, SAMAnswers(), into: &row)
        putSelfEsteem(.pre, preSelfEsteem, into: &row)
        putSelfEsteem(.post, SelfEsteemAnswers(), into: &row)
        putItems("phq9", PredictionRequestBuilder.phq9QuestionIds, answers, into: &row)
        putItems("gad7", gad7QuestionIds, answers, into: &row)
        // Raw option values (3 = strongly agree ... 0 = strongly disagree); the total reverses items 3, 5, 8, 9, 10.
        putItems("rses", PredictionRequestBuilder.rsesQuestionIds, answers, into: &row)

        for dimension in WellBeingDimension.allCases {
            // NaN is outside the range too.
            let probability = prediction.probability(for: dimension).flatMap { (0.0...1.0).contains($0) ? $0 : nil }
            row[dimension.rawValue] = probability.map(JSONValue.double) ?? .null
            row["\(dimension.rawValue)_level"] = JSONValue(probability == nil ? nil : prediction.level(for: dimension)?.rawValue)
        }
        for (index, message) in prediction.messages.prefix(maxMessages).enumerated() {
            let key = messageKey(index)
            row[key] = .string(message.text.prefix(utf16Length: maxMessageLength))
            row["\(key)_category"] = .string(message.category.prefix(utf16Length: maxCategoryLength))
            row["\(key)_relevance"] = message.score
                .flatMap { (-maxMessageScore...maxMessageScore).contains($0) ? JSONValue.double($0) : nil } ?? .null
            row["\(key)_feedback"] = .null
        }
        return row
    }

    /// `like` or `dislike` for each message, keyed by its place in the pipeline's list. A nil comment leaves
    /// the column as it is; an empty one clears a comment uploaded earlier.
    static func reactions(sessionId: String, _ reactions: [Int: MessageReaction], messageCount: Int, comment: String?) -> Row {
        var row: Row = [sessionIdKey: .string(sessionId)]
        for index in 0..<min(messageCount, maxMessages) {
            row["\(messageKey(index))_feedback"] = JSONValue(reactions[index]?.rawValue)
        }
        row["message_comment"] = JSONValue(comment?.prefix(utf16Length: maxCommentLength))
        return row
    }

    static func postTest(sessionId: String, _ sam: SAMAnswers, _ selfEsteem: SelfEsteemAnswers) -> Row {
        var row: Row = [sessionIdKey: .string(sessionId)]
        putSAM(.post, sam, into: &row)
        putSelfEsteem(.post, selfEsteem, into: &row)
        return row
    }

    /// The GAD-7 total, 0 to 21, or nil unless all seven items were answered.
    static func gad7Total(_ answers: [UserAnswer]) -> Int? {
        let scores = gad7QuestionIds.compactMap { itemScore($0, in: answers) }
        return scores.count == gad7QuestionIds.count ? scores.reduce(0, +) : nil
    }

    // MARK: - Parts

    private static func putSAM(_ phase: TestPhase, _ answers: SAMAnswers, into row: inout Row) {
        for dimension in SAMDimension.allCases {
            row["sam_\(phase.rawValue)_\(dimension.rawValue)"] = JSONValue(answers[dimension])
        }
    }

    /// Each item as its score, then the total once all six are answered.
    private static func putSelfEsteem(_ phase: TestPhase, _ answers: SelfEsteemAnswers, into row: inout Row) {
        let checked = answers.sanitized()
        for item in SelfEsteemItem.allCases {
            row["sse_\(phase.rawValue)_\(item.number)"] = JSONValue(checked.score(item))
        }
        row["sse_\(phase.rawValue)_total"] = JSONValue(checked.total)
    }

    private static func putItems(_ prefix: String, _ ids: [Int], _ answers: [UserAnswer], into row: inout Row) {
        for (index, id) in ids.enumerated() {
            row["\(prefix)_\(index + 1)"] = JSONValue(itemScore(id, in: answers))
        }
    }

    /// The score of the option chosen for question `id`, or nil if it was not answered.
    private static func itemScore(_ id: Int, in answers: [UserAnswer]) -> Int? {
        guard case .option(let option)? = answers.last(where: { $0.questionId == id })?.answerValue else { return nil }
        return option.value
    }

    private static func messageKey(_ index: Int) -> String { "message_\(index + 1)" }

    /// In English, the same for Turkish and Persian participants.
    private static func genderLabel(_ gender: PredictionRequest.Gender) -> String {
        switch gender {
        case .male: return "Male"
        case .female: return "Female"
        case .unspecified: return "Not specified"
        }
    }

    /// UTC with milliseconds, e.g. 2026-11-28T09:30:00.123Z. The sheet script turns `*_at` columns into dates.
    private static func timestamp(_ date: Date) -> String {
        // The formatter cuts the fraction off, so .123 stored as .12299 would become .122.
        let rounded = (date.timeIntervalSince1970 * 1000).rounded() / 1000 + 0.0001
        return Date(timeIntervalSince1970: rounded).formatted(Date.ISO8601FormatStyle(includingFractionalSeconds: true))
    }
}

extension String {
    /// The longest start of the text within `utf16Length` UTF-16 units; never half of a surrogate pair.
    func prefix(utf16Length limit: Int) -> String {
        guard utf16.count > limit else { return self }
        var count = 0
        var result = String.UnicodeScalarView()
        for scalar in unicodeScalars {
            count += scalar.utf16.count
            if count > limit { break }
            result.append(scalar)
        }
        return String(result)
    }
}
