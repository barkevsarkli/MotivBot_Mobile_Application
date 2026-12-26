import Foundation
import UIKit

/// Sends finished results to the study's Google Sheet (google-sheets/Code.gs).
protocol ResultUploading {
    /// Queues one row for upload. It is kept on disk until the sheet has stored it.
    func enqueue(_ record: ResultRecord.Row)
    /// Sends every upload still on disk, e.g. one that was made offline.
    func retryPending()
}

/// For builds without MOTIVBOT_RESULTS_URL, for tests and for previews.
struct DisabledResultUploader: ResultUploading {
    func enqueue(_ record: ResultRecord.Row) {}
    func retryPending() {}
}

/// Posts one row to the sheet's Apps Script web app.
struct ResultSheetClient {
    enum Outcome {
        case stored
        /// Offline, a server error, or a reply that is not the script's (Google's error pages).
        case retryLater
        /// The script answered and refused the row: a wrong token or a malformed row.
        case rejected
    }

    static let timeout: TimeInterval = 60

    let url: URL
    let token: String
    let transport: HTTPTransport

    func send(_ record: ResultRecord.Row) async -> Outcome {
        struct Body: Encodable {
            let token: String
            let record: ResultRecord.Row
        }
        struct Reply: Decodable { let ok: Bool }

        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        request.timeoutInterval = Self.timeout
        // Apps Script answers a POST with a redirect to the reply; URLSession follows it with a GET.
        guard let body = try? JSONEncoder().encode(Body(token: token, record: record)) else { return .rejected }
        request.httpBody = body
        guard let (data, response) = try? await transport.data(for: request),
              (200..<300).contains(response.statusCode),
              let reply = try? JSONDecoder().decode(Reply.self, from: data) else { return .retryLater }
        return reply.ok ? .stored : .rejected
    }
}

/// Writes each row to `directory` and sends it right away. If that fails, it is sent again after a growing
/// delay while the app runs, and whenever the app starts or returns to the foreground. The file is deleted
/// once the sheet has stored it.
final class FileResultUploader: ResultUploading {

    static var defaultDirectory: URL {
        URL.applicationSupportDirectory.appendingPathComponent("Uploads", isDirectory: true)
    }

    private let directory: URL
    private let client: ResultSheetClient
    private let retryDelays: [Duration]
    /// Files being sent now, so a file is never sent twice at once.
    private var active: Set<String> = []

    init(
        directory: URL = FileResultUploader.defaultDirectory,
        client: ResultSheetClient,
        retryDelays: [Duration] = [.seconds(60), .seconds(120), .seconds(240), .seconds(480)]
    ) {
        self.directory = directory
        self.client = client
        self.retryDelays = retryDelays
    }

    /// The uploader for the URL and token in Info.plist (set in MotivBot.local.xcconfig), or a disabled one.
    static func configured() -> ResultUploading {
        func value(_ key: String) -> String {
            (Bundle.main.object(forInfoDictionaryKey: key) as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
        }
        guard let url = URL(string: value("MotivBotResultsURL")), url.scheme == "https", url.host != nil else {
            return DisabledResultUploader()
        }
        let configuration = URLSessionConfiguration.ephemeral
        // No cache: the rows hold health data.
        configuration.urlCache = nil
        let transport = URLSessionTransport(session: URLSession(configuration: configuration))
        return FileResultUploader(client: ResultSheetClient(url: url, token: value("MotivBotResultsToken"), transport: transport))
    }

    func enqueue(_ record: ResultRecord.Row) {
        let file = directory.appendingPathComponent("\(UUID().uuidString).json")
        do {
            try prepareDirectory()
            try JSONEncoder().encode(record).write(to: file, options: [.atomic, .completeFileProtection])
        } catch {
            // Without a file the row can still be sent now. The contents are never logged.
        }
        send(record, savedAs: file)
    }

    func retryPending() {
        let files = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)) ?? []
        for file in files where file.pathExtension == "json" && !active.contains(file.lastPathComponent) {
            // Unreadable while the phone is locked: keep it for the next time.
            guard let data = try? Data(contentsOf: file) else { continue }
            guard let record = try? JSONDecoder().decode(ResultRecord.Row.self, from: data) else {
                try? FileManager.default.removeItem(at: file)
                continue
            }
            send(record, savedAs: file)
        }
    }

    private func send(_ record: ResultRecord.Row, savedAs file: URL) {
        let name = file.lastPathComponent
        guard active.insert(name).inserted else { return }
        Task {
            defer { active.remove(name) }
            for delay in retryDelays.map(Optional.some) + [nil] {
                switch await sendInBackground(record) {
                case .stored:
                    try? FileManager.default.removeItem(at: file)
                    return
                case .rejected:
                    // Kept on disk: retryPending() sends it again at the next launch.
                    return
                case .retryLater:
                    guard let delay else { return }
                    try? await Task.sleep(for: delay)
                }
            }
        }
    }

    /// Asks iOS for time to finish the request if the participant leaves the app now.
    private func sendInBackground(_ record: ResultRecord.Row) async -> ResultSheetClient.Outcome {
        var identifier = UIBackgroundTaskIdentifier.invalid
        func end() {
            guard identifier != .invalid else { return }
            UIApplication.shared.endBackgroundTask(identifier)
            identifier = .invalid
        }
        identifier = UIApplication.shared.beginBackgroundTask { end() }
        defer { end() }
        return await client.send(record)
    }

    private func prepareDirectory() throws {
        var directory = self.directory
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try directory.setResourceValues(values)
    }
}
