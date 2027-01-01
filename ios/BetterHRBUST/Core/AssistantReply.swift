import Foundation

/// OpenAI-compatible SSE. Only public answer content belongs in the conversation.
struct AssistantReply {
    enum Failure: Error { case invalid, interrupted, provider }
    private(set) var text = ""
    private(set) var done = false
    private var receivedEvent = false
    private var json = ""

    mutating func consume(_ line: String) throws {
        guard !done else { return }
        if line.hasPrefix("data:") {
            receivedEvent = true
            let value = line.dropFirst(5).trimmingCharacters(in: .whitespacesAndNewlines)
            if value == "[DONE]" { done = true; return }
            if !value.isEmpty { try decode(value) }
        } else if !receivedEvent, !line.hasPrefix(":"), !line.hasPrefix("event:"),
                  !line.hasPrefix("id:"), !line.hasPrefix("retry:") {
            // Some compatible gateways return one JSON document even with stream=true.
            json += line + "\n"
        }
    }

    private mutating func decode(_ payload: String) throws {
        guard let object = try JSONSerialization.jsonObject(with: Data(payload.utf8)) as? [String: Any] else {
            throw Failure.invalid
        }
        if object["error"] != nil { throw Failure.provider }
        guard let first = (object["choices"] as? [[String: Any]])?.first else { return }
        if let delta = first["delta"] as? [String: Any], let part = delta["content"] as? String {
            text += part
        } else if let message = first["message"] as? [String: Any], let answer = message["content"] as? String {
            text = answer
            done = true
        }
        if first["finish_reason"] is String { done = true }
    }

    mutating func finish() throws -> String {
        if !receivedEvent && !json.isEmpty { try decode(json) }
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw Failure.invalid }
        guard done else { throw Failure.interrupted }
        return text
    }
}

enum AssistantBlock: Equatable {
    case paragraph(String)
    case heading(Int, String)
    case item(String, String)
    case quote(String)
    case code(String, String)
    case table([[String]])
    case divider

    static func parse(_ raw: String) -> [Self] {
        let lines = raw.replacingOccurrences(of: "\r\n", with: "\n").components(separatedBy: "\n")
        var blocks: [Self] = []
        var paragraph: [String] = []
        func flush() {
            if !paragraph.isEmpty {
                blocks.append(.paragraph(paragraph.joined(separator: "\n")))
                paragraph.removeAll(keepingCapacity: true)
            }
        }
        func cells(_ line: String) -> [String] {
            line.trimmingCharacters(in: CharacterSet(charactersIn: " |\t"))
                .split(separator: "|", omittingEmptySubsequences: false)
                .map { $0.trimmingCharacters(in: .whitespaces) }
        }
        var i = 0
        while i < lines.count {
            let line = lines[i].trimmingCharacters(in: .whitespaces)
            i += 1
            let heading = line.prefix { $0 == "#" }.count
            let digits = line.prefix { $0.isNumber }
            if line.isEmpty {
                flush()
            } else if line.hasPrefix("~~~") || line.hasPrefix("```") {
                flush()
                let marker = String(line.prefix(3))
                let start = i
                while i < lines.count && !lines[i].trimmingCharacters(in: .whitespaces).hasPrefix(marker) { i += 1 }
                blocks.append(.code(String(line.dropFirst(3)), lines[start..<i].joined(separator: "\n")))
                if i < lines.count { i += 1 }
            } else if line.contains("|"), i < lines.count, lines[i].contains("|"),
                      cells(lines[i]).allSatisfy({ $0.range(of: #"^:?-{3,}:?$"#, options: .regularExpression) != nil }) {
                flush()
                var rows = [cells(line)]
                i += 1
                while i < lines.count && lines[i].contains("|") {
                    rows.append(cells(lines[i]))
                    i += 1
                }
                blocks.append(.table(rows))
            } else if (1...6).contains(heading), line.dropFirst(heading).first == " " {
                flush()
                blocks.append(.heading(heading, String(line.dropFirst(heading + 1))))
            } else if line == "---" || line == "***" || line == "___" {
                flush()
                blocks.append(.divider)
            } else if line.hasPrefix(">") {
                flush()
                blocks.append(.quote(line.dropFirst().trimmingCharacters(in: .whitespaces)))
            } else if ["- ", "+ ", "* "].contains(where: { line.hasPrefix($0) }) {
                flush()
                blocks.append(.item("•", String(line.dropFirst(2))))
            } else if !digits.isEmpty, line.dropFirst(digits.count).hasPrefix(". ") {
                flush()
                blocks.append(.item(String(digits) + ".", String(line.dropFirst(digits.count + 2))))
            } else {
                paragraph.append(line)
            }
        }
        flush()
        return blocks
    }
}
