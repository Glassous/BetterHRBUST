import Foundation

@main
struct ExamHistoryParity {
    struct Response: Decodable { let status: Int; let html: String }
    struct Vector: Decodable { let name: String; let responses: [Response]; let expectedIds: [String]? }
    static func main() async throws {
        let input = URL(fileURLWithPath: CommandLine.arguments[1])
        let vectors = try JSONDecoder().decode([Vector].self, from: Data(contentsOf: input))
        let html = """
        <table><tr><th>课程号</th><th>课程名称</th><th>考试时间</th><th>考试地点</th></tr>
        <tr><td>101</td><td>时间待定课程</td><td></td><td></td></tr>
        <tr><td></td><td>每页显示</td><td>20</td><td>条</td></tr></table>
        """
        precondition(AcademicParsers.parseExams(html).map(\.courseId) == ["101"])
        var timed = ExamItem(courseId:"102", courseName:"测试", time:"2027-01-12 09:00-11:00", location:"", property:"")
        let day = AcademicParsers.parseExamDate(timed.time)!
        AcademicParsers.refreshCountdown(&timed, now:day.addingTimeInterval(11 * 3600 - 1))
        precondition(!timed.isFinished)
        AcademicParsers.refreshCountdown(&timed, now:day.addingTimeInterval(11 * 3600))
        precondition(timed.isFinished)
        var failures = 0
        for vector in vectors {
            var seen: [Int] = []
            var cache = [ExamItem(courseId: "cached", courseName: "旧考试", time: "", location: "", property: "正常考试")]
            do {
                let fetched = try await AcademicParsers.fetchCompleteExamHistory { number in
                    seen.append(number)
                    guard number >= 1 && number <= vector.responses.count else { throw AcademicError.message("unexpected page") }
                    let response = vector.responses[number - 1]
                    guard response.status == 200 else { throw AcademicError.message("HTTP \(response.status)") }
                    return response.html
                }
                cache = fetched
                guard let expected = vector.expectedIds, cache.map(\.courseId) == expected else {
                    print("FAIL \(vector.name): accepted incomplete history"); failures += 1; continue
                }
                if seen != Array(1...vector.responses.count) { print("FAIL \(vector.name): missing pages"); failures += 1; continue }
                if vector.name == "pendingTimeRoom", cache.first?.time != "" || cache.first?.location != "" {
                    print("FAIL pending time/room"); failures += 1; continue
                }
            } catch {
                if vector.expectedIds != nil || cache.map(\.courseId) != ["cached"] {
                    print("FAIL \(vector.name): \(error)"); failures += 1; continue
                }
            }
            print("PASS \(vector.name)")
        }
        if CommandLine.arguments.count > 2 {
            let publicHtml = try String(contentsOfFile: CommandLine.arguments[2], encoding: .utf8)
            let result = AcademicParsers.parseExamHistoryPage(publicHtml)
            if result?.pagination != .init(total: 31, current: 1, pages: 4) || result?.exams.count != 10 {
                print("FAIL public fixture"); failures += 1
            } else { print("PASS real public fixture 10 / 31, four pages") }
        }
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: file) }
        let old = ExamHistoryCache(owner: "fixture-a", records: [ExamItem(courseId: "OLD", courseName: "旧课", time: "", location: "", property: "正常考试")], complete: false)
        try JSONEncoder().encode(old).write(to: file, options: .atomic)
        let restored = try JSONDecoder().decode(ExamHistoryCache.self, from: Data(contentsOf: file))
        if !restored.belongs(to: "fixture-a") || restored.belongs(to: "fixture-b") || restored.complete ||
           restored.records.map(\.courseId) != ["OLD"] { print("FAIL cache ownership/state"); failures += 1 }
        else { print("PASS atomic cache payload roundtrip and owner isolation") }
        print("\(vectors.count) shared scenarios, \(failures) failures")
        if failures > 0 { exit(1) }
    }
}
