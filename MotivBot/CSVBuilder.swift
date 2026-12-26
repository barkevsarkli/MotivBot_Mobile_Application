import Foundation

/// The CSV export. Same layout as CsvBuilder.kt in the Android app, so the analysis scripts read both the same way.
enum CSVBuilder {

    static func build(
        sections: [TestSection],
        answers: [UserAnswer],
        prediction: PredictionResponse?,
        request: PredictionRequest?,
        elevatedRisk: Bool,
        preTest: SAMAnswers,
        postTest: SAMAnswers,
        preSelfEsteem: SelfEsteemAnswers,
        postSelfEsteem: SelfEsteemAnswers,
        string: (String) -> String
    ) -> String {
        var csv = answerRows(sections, answers, string)
        if let prediction, let request {
            csv += resultRows(prediction, request, elevatedRisk)
        }
        // Last, so the blocks above stay where the analysis scripts expect them.
        csv += samRows(preTest, postTest)
        csv += selfEsteemRows(preSelfEsteem.sanitized(), postSelfEsteem.sanitized())
        return csv
    }

    private static func answerRows(_ sections: [TestSection], _ answers: [UserAnswer], _ string: (String) -> String) -> String {
        var csv = "Section,Question,Answer,Score\n"
        for section in sections {
            for question in section.questions {
                guard let answer = answers.first(where: { $0.questionId == question.id }) else { continue }
                let answerText: String
                let scoreText: String
                switch answer.answerValue {
                case .option(let option):
                    answerText = cell(string(option.textKey))
                    scoreText = "\(option.value)"
                case .scale(let value):
                    answerText = "\(value)"
                    scoreText = "\(value)"
                case .text(let text):
                    answerText = cell(text)
                    scoreText = "N/A"
                }
                csv += "\(cell(string(section.titleKey))),\(cell(string(question.textKey))),\(answerText),\(scoreText)\n"
            }
        }
        return csv
    }

    private static func resultRows(_ prediction: PredictionResponse, _ request: PredictionRequest, _ elevatedRisk: Bool) -> String {
        var csv = "\nModel input,Value\n"
        csv += "Age,\(request.age)\n"
        csv += "Gender,\(request.gender.rawValue)\n"
        csv += "Gender (0 = male; 0.5 = not specified; 1 = female),\(request.gender.numericValue)\n"
        csv += "PHQ-9 (0-27),\(request.phq9Score)\n"
        csv += "RSES (0-30),\(request.rsesScore)\n"
        csv += "RSES sent to model (10-40),\(request.pipelineRSESScore)\n"
        csv += "\nDimension,Score,Level\n"
        for dimension in WellBeingDimension.allCases {
            guard let probability = prediction.probability(for: dimension),
                  let level = prediction.level(for: dimension) else { continue }
            csv += "\(dimension.rawValue),\(String(format: "%.3f", probability)),\(level.rawValue)\n"
        }
        csv += "elevated_risk,\(elevatedRisk)\n"
        if let reason = prediction.backupReason {
            csv += "message_source,backup\nbackup_reason,\(reason.rawValue)\n"
        }
        csv += "\nMessage category,Relevance,Message\n"
        for message in prediction.messages {
            csv += "\(cell(message.category)),\(message.score.map { "\($0)" } ?? ""),\(cell(message.text))\n"
        }
        return csv
    }

    private static func samRows(_ pre: SAMAnswers, _ post: SAMAnswers) -> String {
        var csv = "\nSAM (1-9; valence 1 = very unhappy; arousal 1 = very calm; dominance 1 = no control),Before,After\n"
        for dimension in SAMDimension.allCases {
            csv += "\(dimension.rawValue),\(number(pre[dimension])),\(number(post[dimension]))\n"
        }
        return csv
    }

    /// The answer as tapped and its score, before and after, then the totals.
    private static func selfEsteemRows(_ pre: SelfEsteemAnswers, _ post: SelfEsteemAnswers) -> String {
        var csv = "\nState self-esteem (BSSES-6; answer 1 = strongly disagree; 4 = neither; 7 = strongly agree; "
            + "score = answer for item 1 and 8 - answer for items 2-6),Before answer,Before score,After answer,After score\n"
        for item in SelfEsteemItem.allCases {
            csv += "sse_\(item.number),\(number(pre[item])),\(number(pre.score(item))),\(number(post[item])),\(number(post.score(item)))\n"
        }
        return csv + "sse_total (6-42),,\(number(pre.total)),,\(number(post.total))\n"
    }

    private static func number(_ value: Int?) -> String { value.map(String.init) ?? "" }

    /// One cell of free text: line breaks become spaces and commas ";". A spreadsheet runs a cell that starts
    /// with =, +, -, @ or a tab as a formula, so such a cell gets a leading apostrophe.
    static func cell(_ text: String) -> String {
        let flat = text
            .replacingOccurrences(of: "\r\n", with: " ")
            .replacingOccurrences(of: "\n", with: " ")
            .replacingOccurrences(of: "\r", with: " ")
            .replacingOccurrences(of: ",", with: ";")
        guard let first = flat.unicodeScalars.first, "=+-@\t".unicodeScalars.contains(first) else { return flat }
        return "'" + flat
    }
}
