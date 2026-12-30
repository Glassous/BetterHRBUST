import Foundation

enum ElectiveState: String {
    case open
    case closed
    case timeout
    case sessionExpired = "session_expired"
}

struct ElectiveTab: Identifiable, Hashable {
    var id: Int { prop }
    let prop: Int
    let label: String
    let title: String
    let sgid: String
}

struct ElectiveMeta {
    var state: ElectiveState
    var message: String = ""
    var year: String = ""
    var term: String = ""
    var batchMaxNum: Int = 1
    var timeoutMinutes: Double = 5
    var captchaRequired: Bool = true
    var filterFreeGroups: [String] = []
    var openTabs: [ElectiveTab] = []
    var studentUserId: String = ""
    var studentClassId: String = ""
    var studentAreaId: String = ""
    var crossCampusAllowed: Bool = false
    var canAdd: Bool = false
    var canDropGlobal: Bool = false
    var adminCanDrop: Bool = false
    var entryUrl: String = ""
}

struct ElectiveStatus {
    var status: Int = 0
    var message: String = ""
    var isDel: String = "1"
    var canAdd: String = "1"
    var admIsDel: String = "0"
    var area: String = "0"
    var studentAreaId: String = ""
}

struct ElectiveMessages {
    var startTime: String = ""
    var endTime: String = ""
    var ruleMemo: String = ""
}

struct ElectiveArrangement: Hashable {
    let epid: String
    let crGroupId: String
    let sectionName: String
    let hourDist: String
    let roomName: String
    let weeks: String
}

struct ElectiveCapacity {
    let epid: String
    let courseCapability: Int
    let amount: Int
    let remainCapability: Int
}

struct ElectiveCourse: Identifiable, Hashable {
    var id: String { epid }
    let epid: String
    let crGroupId: String
    let cid: String
    let pcourseId: String
    let courseName: String
    let cseq: String
    let alias: String
    let scheduleGroup: String
    let cGroupId: String
    let credit: Double
    let prop: Int
    let depName: String
    let areaId: String
    let areaName: String
    let teacherNames: String
    let isOnline: Bool
    var alreadyTaken: Bool
    var teachers: [String]
    var arrangements: [ElectiveArrangement]
}

struct ElectiveFinishedCourse: Identifiable {
    var id: String { epid }
    let scoreId: String
    let epid: String
    let pcourseId: String
    let courseName: String
    let credit: String
    let prop: Int
    let courseProp: String
    let canDrop: Bool
    let dropLockReason: String
}

struct ElectiveCourseStat: Identifiable {
    var id: Int64 { groupId }
    let groupId: Int64
    let groupName: String
    let reqCredit: Double
    let reqAmount: Int
    let passedCredit: Double
    let passedAmount: Int
}

struct ElectiveCatalogItem: Identifiable {
    let id = UUID()
    let courseCode: String
    let seq: String
    let courseName: String
    let credit: String
    let property: String
    let department: String
    let campus: String
    let capacity: String
    let amount: String
}

struct ElectiveOverview {
    var meta: ElectiveMeta
    var status = ElectiveStatus()
    var messages = ElectiveMessages()
    var finished: [ElectiveFinishedCourse] = []
    var selectedCids: Set<String> = []
    var courseStats: [ElectiveCourseStat] = []
}

struct ElectiveDataset {
    var studentCourses: [[String: Any]] = []
    var freeCourses: [[String: Any]] = []
    var restrictions: [[String: Any]] = []
    var arrByEpid: [String: [ElectiveArrangement]] = [:]
    var arrByCrGroup: [String: [ElectiveArrangement]] = [:]
    var teachersByEpid: [String: [String]] = [:]
}

final class ElectiveService {
    private let client: AcademicHttpClient

    init(client: AcademicHttpClient) {
        self.client = client
    }

    static func parseJsonp(_ raw: String) -> String {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty { return "[]" }
        if text.hasPrefix("[") || text.hasPrefix("{") { return text }
        guard let regex = try? NSRegularExpression(pattern: "^[a-zA-Z_$][\\w$]*\\s*\\(([\\s\\S]*)\\)\\s*;?\\s*$"),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              let range = Range(match.range(at: 1), in: text) else {
            return "[]"
        }
        return String(text[range]).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func parseEntry(_ html: String, entryUrl: String = "") -> ElectiveMeta {
        let text = html.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty {
            return ElectiveMeta(state: .closed, message: L10n.t("选课页面返回空内容", "The registration page returned empty content"), entryUrl: entryUrl)
        }
        let title = firstCapture(in: text, pattern: "(?is)<title[^>]*>([\\s\\S]*?)</title>")
            .replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let visible = text
            .replacingOccurrences(of: "(?is)<script[\\s\\S]*?</script>", with: " ", options: .regularExpression)
            .replacingOccurrences(of: "(?is)<style[\\s\\S]*?</style>", with: " ", options: .regularExpression)
            .replacingOccurrences(of: "<[^>]+>", with: " ", options: .regularExpression)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let hasShell = text.contains("electiveMgs.do")
        if !hasShell && (visible.contains("选课已超时") || visible.contains("请重新登录") || visible.contains("登录信息失效")) {
            return ElectiveMeta(state: .sessionExpired, message: visible.isEmpty ? L10n.t("请重新登录", "Please sign in again") : visible, entryUrl: entryUrl)
        }
        if !hasShell && (title == "错误提示" || title == "提示信息" || visible.contains("现在不能选课") || visible.contains("不在选课时间") || visible.contains("选课未开始") || visible.contains("选课已结束")) {
            let err = firstCapture(in: text, pattern: "(?is)id=[\"']content_margin[\"'][^>]*>([\\s\\S]*?)</")
                .replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            return ElectiveMeta(state: .closed, message: err.isEmpty ? (visible.isEmpty ? L10n.t("现在不能选课！", "Course registration is not open right now.") : visible) : err, entryUrl: entryUrl)
        }

        func strVar(_ name: String) -> String {
            firstCapture(in: text, pattern: "\\bvar\\s+\(name)\\s*=\\s*(?:parseInt\\(\\s*)?[\"']([^\"']*)[\"']")
                .trimmingCharacters(in: .whitespacesAndNewlines)
        }
        func boolVar(_ name: String, defaultValue: Bool) -> Bool {
            let raw = firstCapture(in: text, pattern: "\\bvar\\s+\(name)\\s*=\\s*(true|false)\\b")
            return raw.isEmpty ? defaultValue : raw == "true"
        }

        var meta = ElectiveMeta(
            state: .open,
            year: strVar("year"),
            term: strVar("term"),
            batchMaxNum: max(1, Int(Double(strVar("batchMaxnum")) ?? 1)),
            timeoutMinutes: Double(strVar("selectCourseTime")) ?? 5,
            captchaRequired: boolVar("captchaCode", defaultValue: true),
            crossCampusAllowed: strVar("area") == "1",
            canAdd: strVar("canAdd") == "0",
            canDropGlobal: strVar("isdel") == "0",
            adminCanDrop: strVar("adm_isdel") == "1",
            entryUrl: entryUrl
        )

        let stuRaw = firstCapture(in: text, pattern: "(?m)\\bvar\\s+student\\s*=\\s*(\\{[^\\n;]*\\})\\s*;")
        if let data = stuRaw.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            meta.studentUserId = stringValue(obj["userid"])
            meta.studentClassId = stringValue(obj["classid"])
            meta.studentAreaId = stringValue(obj["studentAreaId"])
        }

        if let regex = try? NSRegularExpression(pattern: "filterFreeGroupList\\s*\\+\\s*[\"']([^\"']+)[\"']") {
            var groups: [String] = []
            for m in regex.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
                if let r = Range(m.range(at: 1), in: text) {
                    for p in text[r].split(separator: ",") {
                        let s = p.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !s.isEmpty && !groups.contains(s) { groups.append(s) }
                    }
                }
            }
            meta.filterFreeGroups = groups
        }

        if let regex = try? NSRegularExpression(pattern: "(?is)<a\\b[^>]*name=[\"']courseprop[\"'][^>]*>([\\s\\S]*?)</a>") {
            for m in regex.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
                guard let fullRange = Range(m.range, in: text),
                      let textRange = Range(m.range(at: 1), in: text) else { continue }
                let tag = String(text[fullRange])
                guard let prop = Int(firstCapture(in: tag, pattern: "data-prop=[\"']?(\\d+)")) else { continue }
                let label = String(text[textRange]).replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression).trimmingCharacters(in: .whitespacesAndNewlines)
                let title = firstCapture(in: tag, pattern: "title=[\"']([^\"']*)[\"']")
                let sgid = firstCapture(in: tag, pattern: "data-sgid=[\"']([^\"']*)[\"']")
                meta.openTabs.append(ElectiveTab(prop: prop, label: label, title: title, sgid: sgid))
            }
        }
        return meta
    }

    static func groupLetter(of name: String) -> String {
        for ch in ["A", "B", "C", "D", "E"] {
            if name.contains("简称\(ch)类") || name.contains("(\(ch)类)") { return ch }
        }
        return ""
    }

    static func checkCanDrop(status: ElectiveStatus, visibleMap: [String: Any]?, prop: Int, commitor: String, epdel: String) -> (Bool, String) {
        if status.isDel != "0" { return (false, L10n.t("当前阶段不允许退课", "Dropping is not allowed in the current phase")) }
        if status.admIsDel != "1" && commitor != "0" { return (false, L10n.t("非本人提交课程，不允许退课", "You cannot drop a course submitted by someone else")) }
        if epdel == "1" { return (false, L10n.t("该课程班已禁止退课", "This class section cannot be dropped")) }
        let vis: String
        switch prop {
        case 0: vis = stringValue(visibleMap?["mVisible"])
        case 1: vis = stringValue(visibleMap?["rVisible"])
        case 2: vis = stringValue(visibleMap?["fVisible"])
        default: vis = ""
        }
        return vis == "0" ? (true, "") : (false, L10n.t("当前类别不允许退课", "Dropping is not allowed for this category"))
    }

    static func filterCourses(
        dataset: ElectiveDataset,
        meta: ElectiveMeta,
        prop: Int,
        sgid: String,
        selectedCids: Set<String>,
        includeTaken: Bool = false
    ) -> [ElectiveCourse] {
        let source = prop == 2 ? dataset.freeCourses : dataset.studentCourses
        let allowedGroups = Set(meta.filterFreeGroups)
        var classBlack = Set<String>()
        var classWhite = Set<String>()
        var classHasWhite = Set<String>()
        for rule in dataset.restrictions where stringValue(rule["prop"]) == "classid" {
            for item in (rule["list"] as? [[String: Any]]) ?? [] {
                let epid = stringValue(item["epid"])
                let cid = stringValue(item["classid"])
                let st = stringValue(item["status"])
                if epid.isEmpty || cid.isEmpty { continue }
                if st == "0" {
                    classHasWhite.insert(epid)
                    if cid == meta.studentClassId { classWhite.insert(epid) }
                } else if st == "1" && cid == meta.studentClassId {
                    classBlack.insert(epid)
                }
            }
        }
        return source.compactMap { o in
            guard Int(stringValue(o["prop"])) == prop else { return nil }
            let epid = stringValue(o["epid"])
            let cid = stringValue(o["cid"])
            let taken = selectedCids.contains(cid)
            if taken && !includeTaken { return nil }
            if !meta.studentAreaId.isEmpty && stringValue(o["aid"]) != meta.studentAreaId { return nil }
            let cg = stringValue(o["cgroupid"])
            if !sgid.isEmpty && !cg.isEmpty && cg != sgid { return nil }
            if prop == 2 {
                if !allowedGroups.isEmpty && !cg.isEmpty && !allowedGroups.contains(cg) { return nil }
                if classBlack.contains(epid) { return nil }
                if classHasWhite.contains(epid) && !classWhite.contains(epid) { return nil }
            }
            let name = stringValue(o["coursename"])
            let teacherNames = stringValue(o["teachernames"])
            let crGroupId = stringValue(o["crgroupid"])
            let arrs = prop < 2 ? (dataset.arrByCrGroup[crGroupId] ?? []) : (dataset.arrByEpid[epid] ?? [])
            return ElectiveCourse(
                epid: epid,
                crGroupId: crGroupId,
                cid: cid,
                pcourseId: stringValue(o["pcourseid"]),
                courseName: name,
                cseq: stringValue(o["cseq"]),
                alias: stringValue(o["alias"]),
                scheduleGroup: stringValue(o["schedulegroupname"]),
                cGroupId: cg,
                credit: Double(stringValue(o["credit"])) ?? 0,
                prop: prop,
                depName: stringValue(o["depname"]),
                areaId: stringValue(o["aid"]),
                areaName: stringValue(o["aname"]),
                teacherNames: teacherNames,
                isOnline: name.contains("网络") || teacherNames.contains("chaoxing.com"),
                alreadyTaken: taken,
                teachers: dataset.teachersByEpid[epid] ?? [],
                arrangements: arrs
            )
        }
    }

    private func makeRandomString() -> String {
        let df = DateFormatter()
        df.dateFormat = "yyyyMMddHHmmss"
        let alphabet = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789")
        let suffix = String((0..<6).map { _ in alphabet.randomElement()! })
        return df.string(from: Date()) + suffix
    }

    /// 初始化选课模块会话（302 至 jumppage.jsp），确保后续选课状态接口与内置浏览器可用。
    func ensureModuleSession() async {
        let modPath = "accessModule.do?moduleId=2050&groupId=&randomString=\(makeRandomString())"
        _ = try? await client.get(modPath, preferred: .utf8)
    }

    func loadOverview() async throws -> ElectiveOverview {
        // 实测必须先经模块入口（302 至 jumppage.jsp）初始化选课会话令牌，否则 electiveStatus.do 会返回 -1「选课超时或者达到最大在线人数！」
        await ensureModuleSession()

        let html = try await client.get("manager/electcourse/elective.do", preferred: .utf8)
        let entryUrl = client.baseUrl + "manager/electcourse/elective.do"
        var meta = Self.parseEntry(html, entryUrl: entryUrl)
        guard meta.state == .open else { return ElectiveOverview(meta: meta) }

        var messages = ElectiveMessages()
        if let msgRaw = try? await client.get("manager/electcourse/electiveMgs.do", preferred: .utf8),
           let mObj = Self.parseJsonObject(msgRaw) {
            messages.startTime = Self.stringValue(mObj["stime"])
            messages.endTime = Self.stringValue(mObj["etime"])
            messages.ruleMemo = Self.stringValue(mObj["electiveCreditRuleMemo"])
        }

        let statusRaw = try await client.get("manager/electcourse/electiveStatus.do", preferred: .utf8)
        guard let statusObj = Self.parseJsonObject(statusRaw) else {
            return ElectiveOverview(meta: meta, messages: messages)
        }
        if (statusObj["status"] as? Int) == -1 || Self.stringValue(statusObj["status"]) == "-1" {
            let errMsg = Self.stringValue(statusObj["message"]).isEmpty ? L10n.t("当前选课通道未开放", "The registration channel is not open") : Self.stringValue(statusObj["message"])
            meta.state = (errMsg.contains("超时") || errMsg.contains("最大在线")) ? .timeout : .closed
            meta.message = errMsg
            return ElectiveOverview(meta: meta, messages: messages)
        }
        let d = statusObj["datas"] as? [String: Any] ?? [:]
        let status = ElectiveStatus(
            status: 0,
            isDel: Self.stringValue(d["isdel"], fallback: "1"),
            canAdd: Self.stringValue(d["canAdd"], fallback: "1"),
            admIsDel: Self.stringValue(d["adm_isdel"], fallback: "0"),
            area: Self.stringValue(d["area"], fallback: "0"),
            studentAreaId: Self.stringValue(d["studentAreaId"])
        )
        meta.canAdd = status.canAdd == "0"
        meta.canDropGlobal = status.isDel == "0"
        meta.adminCanDrop = status.admIsDel == "1"
        meta.crossCampusAllowed = status.area == "1"
        if !status.studentAreaId.isEmpty { meta.studentAreaId = status.studentAreaId }

        var finished: [ElectiveFinishedCourse] = []
        if let finRaw = try? await client.get("manager/electcourse/findElectiveFinshCourse.do", preferred: .utf8),
           let fObj = Self.parseJsonObject(finRaw),
           Self.stringValue(fObj["status"]) != "-1",
           let fData = fObj["datas"] as? [String: Any] {
            let vis = fData["visibleMap"] as? [String: Any]
            for item in (fData["scheduleScoreList"] as? [[String: Any]]) ?? [] {
                let epid = Self.stringValue(item["epid"])
                let name = Self.stringValue(item["coursename"])
                if epid.isEmpty && name.isEmpty { continue }
                let prop = Int(Self.stringValue(item["prop"])) ?? 2
                let (canDrop, reason) = Self.checkCanDrop(status: status, visibleMap: vis, prop: prop, commitor: Self.stringValue(item["commitor"]), epdel: Self.stringValue(item["epdel"]))
                finished.append(ElectiveFinishedCourse(
                    scoreId: Self.stringValue(item["scoreid"]),
                    epid: epid,
                    pcourseId: Self.stringValue(item["pcourseid"]),
                    courseName: name,
                    credit: Self.stringValue(item["credit"]),
                    prop: prop,
                    courseProp: Self.stringValue(item["courseprop"]),
                    canDrop: canDrop,
                    dropLockReason: reason
                ))
            }
        }

        let prop = meta.openTabs.first?.prop ?? 2
        var selectedCids = Set<String>()
        if let cidRaw = try? await client.get("manager/electcourse/findSelectedCidList.do?prop=\(prop)", preferred: .utf8) {
            selectedCids = Set(cidRaw.split(separator: ",").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty })
        }

        var courseStats: [ElectiveCourseStat] = []
        if !meta.studentUserId.isEmpty,
           let csRaw = try? await client.get("manager/electcourse/findCourseStatistics.do?userid=\(meta.studentUserId)", preferred: .utf8),
           let arr = Self.parseJsonArray(csRaw) {
            courseStats = arr.compactMap { o in
                ElectiveCourseStat(
                    groupId: Int64(Self.stringValue(o["courseGroupId"])) ?? 0,
                    groupName: Self.stringValue(o["courseGroupName"]),
                    reqCredit: Double(Self.stringValue(o["reqCredit"])) ?? 0,
                    reqAmount: Int(Self.stringValue(o["reqAmount"])) ?? 0,
                    passedCredit: Double(Self.stringValue(o["passedCredit"])) ?? 0,
                    passedAmount: Int(Self.stringValue(o["passedAmount"])) ?? 0
                )
            }
        }

        return ElectiveOverview(meta: meta, status: status, messages: messages, finished: finished, selectedCids: selectedCids, courseStats: courseStats)
    }

    func loadDataset(meta: ElectiveMeta) async -> ElectiveDataset {
        func fetchArr(_ path: String) async -> [[String: Any]] {
            guard let raw = try? await client.get(path, preferred: .utf8) else { return [] }
            return Self.parseJsonArray(Self.parseJsonp(raw)) ?? []
        }
        async let arrs = fetchArr("tmpfile/ScCourseArrangementList.json")
        async let teachers = fetchArr("tmpfile/Schoolteaching.json")
        async let restricts = fetchArr("tmpfile/ScStuCourseFreeRestrict.json")
        async let free = fetchArr("tmpfile/ScStuCourseFreeList.json")
        async let stu: [[String: Any]] = meta.studentUserId.isEmpty ? [] : await fetchArr("tmpfile/s\(meta.studentUserId).json")

        var ds = ElectiveDataset(
            studentCourses: await stu,
            freeCourses: await free,
            restrictions: await restricts
        )
        for o in await arrs {
            let a = ElectiveArrangement(
                epid: Self.stringValue(o["epid"]),
                crGroupId: Self.stringValue(o["crgroupid"]),
                sectionName: Self.stringValue(o["sectionname"]),
                hourDist: Self.stringValue(o["hname"]),
                roomName: Self.stringValue(o["rname"]),
                weeks: Self.stringValue(o["weeks"])
            )
            if !a.epid.isEmpty { ds.arrByEpid[a.epid, default: []].append(a) }
            if !a.crGroupId.isEmpty { ds.arrByCrGroup[a.crGroupId, default: []].append(a) }
        }
        for o in await teachers {
            let epid = Self.stringValue(o["epid"])
            let name = Self.stringValue(o["realname"])
            if !epid.isEmpty && !name.isEmpty && !(ds.teachersByEpid[epid]?.contains(name) ?? false) {
                ds.teachersByEpid[epid, default: []].append(name)
            }
        }
        return ds
    }

    func refreshCapacities(epids: [String]) async throws -> [String: ElectiveCapacity] {
        var map: [String: ElectiveCapacity] = [:]
        let clean = epids.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        var idx = 0
        while idx < clean.count {
            let end = min(idx + 200, clean.count)
            let chunk = Array(clean[idx..<end])
            idx = end
            let body = chunk.map { "epid=\($0.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? $0)" }.joined(separator: "&")
            let raw = try await client.postEncoded(
                "manager/electcourse/findCoursecapabilityAmount.do",
                encodedBody: body,
                referer: client.baseUrl + "manager/electcourse/elective.do",
                preferred: .utf8
            )
            if let arr = Self.parseJsonArray(raw) {
                for o in arr {
                    let id = Self.stringValue(o["epid"])
                    if !id.isEmpty {
                        map[id] = ElectiveCapacity(
                            epid: id,
                            courseCapability: Int(Self.stringValue(o["courseCapability"])) ?? 0,
                            amount: Int(Self.stringValue(o["amount"])) ?? 0,
                            remainCapability: Int(Self.stringValue(o["remainCapability"])) ?? 0
                        )
                    }
                }
            }
        }
        return map
    }

    func fetchCaptcha() async throws -> Data {
        try await client.getBytes("manager/electcourse/getCaptcha.do?\(Int(Date().timeIntervalSince1970 * 1000))")
    }

    func submitAdd(epids: [String], captchaCode: String, needCaptcha: Bool) async throws -> (Int, String) {
        if needCaptcha {
            let encoded = captchaCode.trimmingCharacters(in: .whitespacesAndNewlines)
                .addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
            let chk = try await client.post("manager/electcourse/checkCaptcha.do?captchaCode=\(encoded)", fields: [:], preferred: .utf8)
            if chk.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() != "true" {
                return (-1, L10n.t("验证码不正确，请刷新重试", "Incorrect verification code. Refresh and try again."))
            }
        }
        let joined = epids.joined(separator: ",").addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        let raw = try await client.get("manager/electcourse/electiveSelectCourseAdd.do?epid=\(joined)", preferred: .utf8)
        let obj = Self.parseJsonObject(raw) ?? [:]
        let outerStatus = Int(Self.stringValue(obj["status"], fallback: "-1")) ?? -1
        if let res = obj["result"] as? [String: Any] {
            let innerStatus = Int(Self.stringValue(res["status"], fallback: "\(outerStatus)")) ?? outerStatus
            return (outerStatus == 0 ? innerStatus : outerStatus, Self.stringValue(res["message"]))
        }
        if let list = obj["resultList"] as? [[String: Any]] {
            let joinedMsg = list.map { "\(Self.stringValue($0["coursename"])): \(Self.stringValue($0["message"]))" }.joined(separator: "；")
            let failed = list.compactMap { Int(Self.stringValue($0["status"], fallback: "0")) }.first { $0 != 0 }
            let eff = outerStatus == 0 ? (failed ?? 0) : outerStatus
            return (eff, joinedMsg)
        }
        return (outerStatus, Self.stringValue(obj["message"]))
    }

    func submitDrop(epid: String, rollId: String) async throws -> (Int, String) {
        let e = epid.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? epid
        let r = rollId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? rollId
        let raw = try await client.get("manager/electcourse/electiveRemovestusc.do?epid=\(e)&rollId=\(r)", preferred: .utf8)
        let obj = Self.parseJsonObject(raw) ?? [:]
        return (Int(Self.stringValue(obj["status"], fallback: "-1")) ?? -1, Self.stringValue(obj["message"]))
    }

    private static func parseJsonObject(_ raw: String) -> [String: Any]? {
        guard let data = raw.trimmingCharacters(in: .whitespacesAndNewlines).data(using: .utf8) else { return nil }
        return try? JSONSerialization.jsonObject(with: data) as? [String: Any]
    }

    private static func parseJsonArray(_ raw: String) -> [[String: Any]]? {
        guard let data = raw.trimmingCharacters(in: .whitespacesAndNewlines).data(using: .utf8) else { return nil }
        return try? JSONSerialization.jsonObject(with: data) as? [[String: Any]]
    }

    private static func stringValue(_ value: Any?, fallback: String = "") -> String {
        guard let value else { return fallback }
        if let s = value as? String { return s.trimmingCharacters(in: .whitespacesAndNewlines) }
        if let n = value as? NSNumber { return n.stringValue }
        return fallback
    }

    private static func firstCapture(in text: String, pattern: String) -> String {
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              match.numberOfRanges > 1,
              let range = Range(match.range(at: 1), in: text) else { return "" }
        return String(text[range])
    }
}
