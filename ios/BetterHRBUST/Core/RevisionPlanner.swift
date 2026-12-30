import Foundation

struct RevisionExamInput: Codable {
    var courseId: String
    var courseName: String
    var time: String
    var location: String? = nil
    var property: String? = nil
}

struct RevisionCourseInput: Codable {
    var courseId: String
    var courseName: String
    var credit: Double?
    var examWay: String? = nil
    var property: String? = nil
}

struct RevisionPeriod {
    var label: String
    var startDate: String
    var endDate: String
}

struct RevisionExam: Identifiable {
    var id: String
    var name: String
    var timeLabel: String
    var day: Date?
    var start: Date?
    var credit: Double?
    var assessment: String
}

struct RevisionTask: Codable, Equatable, Identifiable {
    var id: String
    var title: String
    var minutes: Int
    var done: Int = 0
}

struct RevisionRecord: Codable, Equatable {
    var name: String
    var tasks: [RevisionTask]
}

struct RevisionPlan: Codable, Equatable {
    var version = 1
    var budget = 180
    var exams: [String: RevisionRecord] = [:]
}

struct RevisionChunk: Identifiable {
    var id: String { examKey + ":" + taskId }
    var examKey: String
    var course: String
    var taskId: String
    var title: String
    var minutes: Int
    var expectedDone: Int
}

struct RevisionDay: Identifiable {
    var id: Date { day }
    var day: Date
    var total: Int
    var chunks: [RevisionChunk]
}

struct RevisionUnallocated: Identifiable {
    var id: String
    var course: String
    var reason: String
    var minutes: Int
}

struct RevisionAllocation {
    var today: Date
    var days: [RevisionDay]
    var unallocated: [RevisionUnallocated]
}

enum RevisionChange {
    case budget(Int)
    case add(RevisionExam, String)
    case edit(RevisionExam, String, String, Int)
    case delete(RevisionExam, String)
    case checked(RevisionExam, String, Bool)
    case progress(RevisionExam, String, Int, expectedDone: Int)
}

enum RevisionPlannerError: LocalizedError {
    case invalidPlan, invalidTask, staleProgress, storage, noOwner
    var errorDescription: String? {
        switch self {
        case .invalidPlan: return "复习计划格式异常或记录达到上限。"
        case .invalidTask: return "任务已变更或标题为空，单门考试最多30项任务。"
        case .staleProgress: return "任务进度已变更，请刷新后再操作。"
        case .storage: return "复习计划未能保存，请重试。"
        case .noOwner: return "请先确认当前登录账号。"
        }
    }
}

enum RevisionPlanner {
    static var calendar: Calendar {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "Asia/Shanghai")!
        return c
    }

    static func isoDay(_ date: Date) -> String {
        let parts = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year!, parts.month!, parts.day!)
    }

    private static func trim(_ value: String?) -> String { (value ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
    private static func match(_ text: String, _ pattern: String) -> [Int]? {
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { return nil }
        let values = (1..<match.numberOfRanges).compactMap { index -> Int? in
            guard let range = Range(match.range(at: index), in: text) else { return nil }
            return Int(text[range])
        }
        return values.count == match.numberOfRanges - 1 ? values : nil
    }
    static func parse(_ raw: String) -> (Date, Date?)? {
        let text = raw.precomposedStringWithCompatibilityMapping
        guard let d = match(text, "([0-9]{4})[-/.年]([0-9]{1,2})[-/.月]([0-9]{1,2})"),
              let day = calendar.date(from: DateComponents(year: d[0], month: d[1], day: d[2])),
              isoDay(day) == String(format: "%04d-%02d-%02d", d[0], d[1], d[2]) else { return nil }
        guard let r = match(text, #"([0-9]{1,2}):([0-9]{2})\s*(?:[-–—~～]+|至|to)\s*([0-9]{1,2}):([0-9]{2})"#),
              (0..<24).contains(r[0]), (0..<24).contains(r[2]),
              (0..<60).contains(r[1]), (0..<60).contains(r[3]),
              r[2]*60 + r[3] > r[0]*60 + r[1],
              let start = calendar.date(bySettingHour: r[0], minute: r[1], second: 0, of: day) else { return (day, nil) }
        return (day, start)
    }

    private static func key(_ strings: [String]) -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.withoutEscapingSlashes]
        return String(decoding: (try? encoder.encode(strings)) ?? Data(), as: UTF8.self)
    }
    private static func matchingCourse(_ exam: RevisionExamInput, _ courses: [RevisionCourseInput]) -> RevisionCourseInput? {
        let id = trim(exam.courseId), name = trim(exam.courseName)
        var candidates = id.isEmpty ? [] : courses.filter { trim($0.courseId) == id }
        if candidates.isEmpty && !name.isEmpty {
            candidates = courses.filter { trim($0.courseName) == name && (id.isEmpty || trim($0.courseId).isEmpty) }
        }
        guard let first = candidates.first,
              candidates.allSatisfy({ $0.credit == first.credit && trim($0.examWay) == trim(first.examWay) && trim($0.property) == trim(first.property) }) else { return nil }
        return first
    }
    static func exams(_ raw: [RevisionExamInput], courses: [RevisionCourseInput], now: Date, periods: [RevisionPeriod]) -> [RevisionExam] {
        let today = calendar.startOfDay(for: now)
        var seen: Set<String> = []
        var groups: [String: [(RevisionExam, String)]] = [:]
        for exam in raw {
            let id = trim(exam.courseId)
            let name = trim(exam.courseName).isEmpty ? id : trim(exam.courseName)
            guard !name.isEmpty else { continue }
            let date = parse(exam.time), course = matchingCourse(exam, courses)
            if let date = date {
                if date.0 < today || date.1.map({ $0 <= now }) == true { continue }
            } else if course == nil { continue }
            let day = isoDay(date?.0 ?? today)
            let period = periods.first { $0.startDate <= day && day <= $0.endDate }?.label ?? day
            let kind = trim(exam.property).isEmpty ? "考试" : trim(exam.property)
            let base = "exam:" + key([period, id.isEmpty ? name : id, kind])
            let signature = key([base, trim(exam.time), trim(exam.location)])
            guard seen.insert(signature).inserted else { continue }
            let credit = course?.credit.flatMap { $0.isFinite && $0 >= 0 ? $0 : nil }
            let label = date?.1 != nil ? trim(exam.time) : (date != nil ? "\(day) · 时间待定" : "考试时间待定")
            let item = RevisionExam(id: base, name: name, timeLabel: label, day: date?.0, start: date?.1, credit: credit, assessment: trim(course?.examWay))
            groups[base, default: []].append((item, signature))
        }
        return sorted(groups.values.flatMap { entries in
            entries.map { entry, signature in
                var item = entry
                if entries.count > 1 { item.id = signature }
                return item
            }
        })
    }

    private static func sorted(_ exams: [RevisionExam]) -> [RevisionExam] {
        exams.sorted {
            if $0.day != $1.day { return ($0.day ?? .distantFuture) < ($1.day ?? .distantFuture) }
            if $0.start != $1.start { return ($0.start ?? .distantFuture) < ($1.start ?? .distantFuture) }
            if $0.name != $1.name { return $0.name < $1.name }
            return $0.id < $1.id
        }
    }
    private static func clamp(_ value: Int, _ low: Int, _ high: Int) -> Int { min(max(value, low), high) }
    private static func quarter(_ value: Double) -> Int { max(15, Int((value / 15).rounded()) * 15) }
    static func suggested(_ exam: RevisionExam) -> [RevisionTask] {
        let total = exam.credit.flatMap { $0 > 0 ? clamp(quarter(min($0, 8) * 90), 60, 720) : nil } ?? 120
        let outline = quarter(Double(total) * 0.30), practice = quarter(Double(total) * 0.50)
        return [RevisionTask(id: "outline", title: "梳理考点与复习资料", minutes: outline),
                RevisionTask(id: "practice", title: "练习题或往年试卷", minutes: practice),
                RevisionTask(id: "review", title: "整理错题与易错点", minutes: max(15, total - outline - practice))]
    }
    static func tasks(_ plan: RevisionPlan, _ exam: RevisionExam) -> [RevisionTask] {
        plan.exams[exam.id]?.tasks ?? suggested(exam)
    }

    static func normalized(_ plan: RevisionPlan) throws -> RevisionPlan {
        guard plan.version == 1, plan.exams.count <= 120 else { throw RevisionPlannerError.invalidPlan }
        var result = RevisionPlan(budget: clamp(plan.budget, 15, 480))
        for (key, record) in plan.exams {
            guard (key.hasPrefix("exam:") || key.hasPrefix("[\"exam:")), key.count <= 1024, record.tasks.count <= 30 else { throw RevisionPlannerError.invalidPlan }
            var ids: Set<String> = []
            let tasks = try record.tasks.map { task -> RevisionTask in
                let id = String(trim(task.id).prefix(80)), title = String(trim(task.title).prefix(80))
                guard !id.isEmpty, !title.isEmpty, ids.insert(id).inserted else { throw RevisionPlannerError.invalidPlan }
                let minutes = clamp(task.minutes, 5, 720)
                return RevisionTask(id: id, title: title, minutes: minutes, done: clamp(task.done, 0, minutes))
            }
            result.exams[key] = RevisionRecord(name: String(trim(record.name).prefix(120)), tasks: tasks)
        }
        return result
    }
    static func apply(_ original: RevisionPlan, _ action: RevisionChange) throws -> RevisionPlan {
        var plan = try normalized(original)
        if case .budget(let value) = action { plan.budget = clamp(value, 15, 480); return plan }
        var exam: RevisionExam
        switch action {
        case .budget: return plan
        case .add(let value, _), .edit(let value, _, _, _), .delete(let value, _), .checked(let value, _, _), .progress(let value, _, _, _): exam = value
        }
        var tasks = tasks(plan, exam)
        func index(_ id: String) throws -> Int {
            guard let result = tasks.firstIndex(where: { $0.id == id }) else { throw RevisionPlannerError.invalidTask }
            return result
        }
        switch action {
        case .budget: break
        case .add(_, let raw):
            let title = String(trim(raw).prefix(80))
            guard !title.isEmpty, tasks.count < 30 else { throw RevisionPlannerError.invalidTask }
            var n = 1
            while tasks.contains(where: { $0.id == "custom-\(n)" }) { n += 1 }
            tasks.append(RevisionTask(id: "custom-\(n)", title: title, minutes: 30))
        case .edit(_, let id, let raw, let value):
            let title = String(trim(raw).prefix(80)), i = try index(id)
            guard !title.isEmpty else { throw RevisionPlannerError.invalidTask }
            tasks[i].title = title
            tasks[i].minutes = clamp(value, 5, 720)
            tasks[i].done = min(tasks[i].done, tasks[i].minutes)
        case .delete(_, let id): tasks.remove(at: try index(id))
        case .checked(_, let id, let checked):
            let i = try index(id)
            tasks[i].done = checked ? tasks[i].minutes : 0
        case .progress(_, let id, let minutes, let expectedDone):
            let i = try index(id)
            guard tasks[i].done == expectedDone else { throw RevisionPlannerError.staleProgress }
            tasks[i].done = clamp(tasks[i].done + clamp(minutes, -720, 720), 0, tasks[i].minutes)
        }
        plan.exams[exam.id] = RevisionRecord(name: exam.name, tasks: tasks)
        return try normalized(plan)
    }

    static func allocate(_ entries: [RevisionExam], plan: RevisionPlan, now: Date) -> RevisionAllocation {
        let today = calendar.startOfDay(for: now), budget = clamp(plan.budget, 15, 480)
        struct State { var exam: RevisionExam; var tasks: [RevisionTask]; var left: [Int] }
        var states = sorted(entries).map { exam -> State in
            let items = tasks(plan, exam)
            return State(exam: exam, tasks: items, left: items.map { max(0, $0.minutes - $0.done) })
        }
        var days: [RevisionDay] = []
        for n in 0..<45 {
            guard let day = calendar.date(byAdding: .day, value: n, to: today),
                  let tomorrow = calendar.date(byAdding: .day, value: 1, to: day) else { continue }
            let dayBudget = n == 0 ? clamp(Int(tomorrow.timeIntervalSince(now) / 60), 0, budget) : budget
            var used = 0, chunks: [RevisionChunk] = []
            for i in states.indices {
                guard let due = states[i].exam.day, due >= day else { continue }
                let cutoff = due == day ? states[i].exam.start.map { Int($0.timeIntervalSince(max(now, day)) / 60) - 30 } ?? 0 : dayBudget
                var room = max(0, min(dayBudget, cutoff) - used)
                for j in states[i].tasks.indices {
                    guard room > 0 else { break }
                    let mins = min(states[i].left[j], room), task = states[i].tasks[j], exam = states[i].exam
                    guard mins > 0 else { continue }
                    chunks.append(RevisionChunk(examKey: exam.id, course: exam.name, taskId: task.id, title: task.title, minutes: mins, expectedDone: task.done))
                    used += mins; room -= mins; states[i].left[j] -= mins
                }
                if used >= dayBudget { break }
            }
            if !chunks.isEmpty { days.append(RevisionDay(day: day, total: used, chunks: chunks)) }
        }
        let missing = states.compactMap { state -> RevisionUnallocated? in
            let mins = state.left.reduce(0, +)
            return mins > 0 ? RevisionUnallocated(id: state.exam.id, course: state.exam.name, reason: state.exam.day == nil ? "unknown-time" : "deadline", minutes: mins) : nil
        }
        return RevisionAllocation(today: today, days: days, unallocated: missing)
    }
}

/// Plan documents never share the general academic cache; a verified account gets its own key.
final class RevisionPlanStore {
    private let defaults: UserDefaults
    private static let lock = NSLock()
    init(defaults: UserDefaults = .standard) { self.defaults = defaults }
    private func key(_ owner: String) throws -> String {
        guard !owner.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw RevisionPlannerError.noOwner }
        return "revision_plan_v1_" + Data(owner.utf8).base64EncodedString()
    }
    func load(_ owner: String) throws -> RevisionPlan {
        Self.lock.lock(); defer { Self.lock.unlock() }
        return try read(key(owner))
    }
    private func read(_ key: String) throws -> RevisionPlan {
        guard let data = defaults.data(forKey: key) else { return RevisionPlan() }
        return try RevisionPlanner.normalized(JSONDecoder().decode(RevisionPlan.self, from: data))
    }
    func update(_ owner: String, action: RevisionChange) throws -> RevisionPlan {
        Self.lock.lock(); defer { Self.lock.unlock() }
        let key = try key(owner)
        let result = try RevisionPlanner.apply(read(key), action)
        let data = try JSONEncoder().encode(result)
        defaults.set(data, forKey: key)
        guard defaults.data(forKey: key) == data else { throw RevisionPlannerError.storage }
        return result
    }
}
