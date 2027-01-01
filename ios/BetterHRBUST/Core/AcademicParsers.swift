import Foundation
import SwiftSoup

enum AcademicParsers {
    static func isLoginPage(_ html: String?) -> Bool {
        guard let html, !html.isEmpty else { return false }
        if html.contains("j_acegi_security_check") || html.contains("name=\"j_captcha\"") || html.contains("name='j_captcha'") {
            return true
        }
        return html.contains("请重新登录") || html.contains("登录信息失效")
    }

    static func parseLoginFailureReason(_ html: String?) -> String {
        guard let html, !html.isEmpty else { return L10n.t("登录失败，请检查学号与密码", "Sign-in failed. Please check your student ID and password.") }
        let text = (try? SwiftSoup.parse(html).text()) ?? html
        if text.range(of: #"锁定|已冻结|已禁用|accountLocked"#, options: [.regularExpression, .caseInsensitive]) != nil {
            return L10n.t("账号已被系统锁定，请稍后再试", "This account is locked. Please try again later.")
        }
        if text.range(of: #"用户不存在|学号不存在|用户名不存在"#, options: .regularExpression) != nil {
            return L10n.t("该学号不存在", "This student ID does not exist.")
        }
        if text.range(of: #"验证码\s*(?:输入|校验|验证)?\s*(错误|已?过期|失效|不正确|无效)|captcha\s*(invalid|incorrect|expired)"#, options: [.regularExpression, .caseInsensitive]) != nil {
            return L10n.t("验证码错误或已过期，请刷新重试", "Verification code is incorrect or expired. Refresh and try again.")
        }
        if text.range(of: #"密码\s*(?:输入)?\s*(错误|不正确|无效)|badCredentials|Bad credentials"#, options: [.regularExpression, .caseInsensitive]) != nil {
            return L10n.t("学号或密码错误", "Incorrect student ID or password.")
        }
        return L10n.t("登录失败，请检查学号与密码", "Sign-in failed. Please check your student ID and password.")
    }

    static func parseStudentContext(_ html: String) -> StudentContext {
        var studentId = ""
        var year = ""
        if let match = html.captureGroups(#"studentid=["']?(\d+)["']?[\s\S]*?year=["']?(\d+)["']?"#) {
            studentId = match[0]
            year = match[1]
        } else {
            studentId = html.firstMatch(#"studentid\s*=\s*["']?(\d+)["']?"#) ?? ""
            year = html.firstMatch(#"year\s*=\s*["']?(\d+)["']?"#) ?? ""
        }
        var term = ""
        var verifiedTerm = false
        var courses: [CurrentCourseItem] = []
        if let doc = try? SwiftSoup.parse(html) {
            if let termSelect = try? doc.select("select[name=term]").first() {
                let explicit = try? termSelect.select("option[selected]").first()
                let selected = explicit ?? (try? termSelect.select("option").first())
                term = (try? selected?.val()) ?? ""
                let selectedYear = try? doc.select("select[name=year] option[selected]").first()?.val()
                verifiedTerm = explicit != nil && selectedYear == year && !studentId.isEmpty && !year.isEmpty
            }
            if let table = try? doc.select("table.infolist_tab").first() {
                let rows = (try? table.select("tr.infolist_common").array()) ?? []
                for tr in rows {
                    let tds = (try? tr.select("td").array()) ?? []
                    if tds.count >= 6 {
                        courses.append(
                            CurrentCourseItem(
                                courseId: text(tds, 0),
                                courseSeq: text(tds, 1),
                                courseName: text(tds, 2),
                                teacher: text(tds, 3),
                                credit: Double(text(tds, 4)) ?? 0,
                                property: text(tds, 5),
                                examWay: text(tds, 6),
                                examType: text(tds, 7),
                                timeAndPlace: text(tds, 9)
                            )
                        )
                    }
                }
            }
        }
        return StudentContext(studentId: studentId, year: year, term: term, courses: courses, verifiedTerm: verifiedTerm)
    }

    static func parsePersonalInfo(_ html: String) -> PersonalInfo {
        var info = PersonalInfo(statusKnown: false)
        guard let doc = try? SwiftSoup.parse(html) else { return info }
        if let photo = try? doc.select("img[src*=loadphoto_added.jsdo], img[src*=showStudentImage.jsp]").first() {
            info.photoUrl = (try? photo.attr("src")) ?? ""
        }
        if let form = try? doc.select("table.form").first() {
            let rows = (try? form.select("tr").array()) ?? []
            for row in rows {
                let ths = (try? row.select("th").array()) ?? []
                let tds = (try? row.select("td").array()) ?? []
                for i in 0..<min(ths.count, tds.count) {
                    let key = ((try? ths[i].text()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    let value = ((try? tds[i].text()) ?? "").replacingOccurrences(of: "\u{00A0}", with: "").trimmingCharacters(in: .whitespacesAndNewlines)
                    if key.contains("用户名") { info.studentNumber = value }
                    else if key.contains("真实姓名") { info.realName = value }
                    else if key.contains("所在院系") { info.college = value }
                    else if key.contains("专业") && !key.contains("方向") { info.major = value }
                    else if key.contains("方向") { info.direction = value }
                    else if key.contains("学生类别") { info.studentType = value }
                    else if key.contains("年级") { info.grade = value }
                    else if key.contains("班级") { info.className = value }
                    else if key.contains("证件号码") { info.idCard = value }
                    else if key.contains("电子邮箱") { info.email = value }
                    else if key.contains("联系电话") { info.phone = value }
                    else if key.contains("通讯地址") { info.address = value }
                    else if key.contains("邮政编码") { info.postalCode = value }
                    else if key.contains("学籍状态") || key.contains("在籍状态") {
                        info.status = value
                        info.statusKnown = !value.isEmpty
                    }
                }
            }
        }
        if let table = try? doc.select("table.datalist").first() {
            let rows = (try? table.select("tr.infolist_hr_common, tr.infolist_common").array()) ?? []
            for tr in rows {
                let tds = (try? tr.select("td").array()) ?? []
                if tds.count >= 4 {
                    info.changes.append(StatusChange(type: text(tds, 0), date: text(tds, 1), reason: text(tds, 2), remark: text(tds, 3)))
                }
            }
        }
        return info
    }

    static func parseTimetable(_ html: String, expectedRows: Int = 6) -> TimetableResult {
        var cells: [TimetableCell] = []
        var unarranged: [UnarrangedCourse] = []
        var completeGrid = false
        guard let doc = try? SwiftSoup.parse(html) else { return TimetableResult() }
        if let table = try? doc.select("table#timetable").first() {
            let rows = (try? table.select("tr.infolist_hr_common").array()) ?? []
            completeGrid = rows.count == expectedRows && (expectedRows == 6 || expectedRows == 12)
            for (rowIndex, tr) in rows.enumerated() {
                let th = try? tr.select("th").first()
                let sectionLabel = ((try? th?.text()) ?? "").replacingOccurrences(of: "<br>", with: "").trimmingCharacters(in: .whitespacesAndNewlines)
                let tds = (try? tr.select("td").array()) ?? []
                if tds.count != 7 { completeGrid = false }
                for (dayIndex, td) in tds.enumerated() {
                    if !((try? td.attr("id")) ?? "").hasPrefix("\(dayIndex + 1)-") ||
                        !(["", "1"].contains((try? td.attr("colspan")) ?? "")) ||
                        !(["", "1"].contains((try? td.attr("rowspan")) ?? "")) {
                        completeGrid = false
                    }
                    let rawHtml = ((try? td.html()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    let plain = ((try? td.text()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    if rawHtml.isEmpty || rawHtml == "&nbsp;" || plain.isEmpty { continue }
                    let lines = rawHtml
                        .replacingOccurrences(of: #"<br\s*/?>"#, with: "\n", options: [.regularExpression, .caseInsensitive])
                        .replacingOccurrences(of: #"<[^>]+>"#, with: "", options: .regularExpression)
                        .components(separatedBy: "\n")
                        .map { decodeEntities($0).trimmingCharacters(in: .whitespacesAndNewlines) }
                        .filter { !$0.isEmpty }
                    if lines.isEmpty { continue }
                    var courseName = lines[0]
                    var courseSeq = ""
                    if let groups = courseName.captureGroups(#"<<?(.*?)(?:>>|;)?(?:\s*;\s*(\d+))?$"#) {
                        courseName = groups[0]
                        if groups.count > 1 { courseSeq = groups[1] }
                    }
                    courseName = courseName.replacingOccurrences(of: #"^[<《]+|[>》]+$"#, with: "", options: .regularExpression).trimmingCharacters(in: .whitespaces)
                    let fields = splitCellFields(lines)
                    let id = (try? td.attr("id")) ?? ""
                    var day = dayIndex + 1
                    var courseId = ""
                    if !id.isEmpty {
                        let parts = id.split(separator: "-")
                        if let parsed = Int(parts[0]), (1...7).contains(parsed) { day = parsed }
                        if parts.count > 1, parts[1].allSatisfy(\.isNumber) { courseId = String(parts[1]) }
                    }
                    cells.append(
                        TimetableCell(
                            id: id.isEmpty ? "\(day)-\(rowIndex)-\(courseName)" : id,
                            courseId: courseId,
                            day: day,
                            sectionIndex: rowIndex + 1,
                            sectionLabel: sectionLabel.isEmpty ? "第\(rowIndex + 1)大节" : sectionLabel,
                            courseName: courseName,
                            courseSeq: courseSeq,
                            location: fields.location,
                            teacher: fields.teacher,
                            weeks: fields.weeks,
                            hoursType: fields.hoursType,
                            rawLines: lines
                        )
                    )
                }
            }
        }
        if let table = try? doc.select("table#noArrangement").first() {
            let rows = (try? table.select("tr").array()) ?? []
            for i in rows.indices.dropFirst() {
                let tds = (try? rows[i].select("td").array()) ?? []
                if tds.count >= 8 {
                    unarranged.append(
                        UnarrangedCourse(
                            courseId: text(tds, 0), courseName: text(tds, 1), courseSeq: text(tds, 2),
                            teacher: text(tds, 3), mergeClass: text(tds, 4), weeks: text(tds, 5),
                            day: text(tds, 6), location: text(tds, 7)
                        )
                    )
                }
            }
        }
        return TimetableResult(cells: cells, unarranged: unarranged, completeGrid: completeGrid)
    }

    static func splitCellFields(_ lines: [String]) -> (location: String, teacher: String, weeks: String, hoursType: String) {
        let fallback = (
            location: lines.indices.contains(1) ? lines[1] : "",
            teacher: lines.indices.contains(2) ? lines[2] : "",
            weeks: lines.indices.contains(3) ? lines[3] : "",
            hoursType: lines.indices.contains(4) ? lines[4] : ""
        )
        let rest = Array(lines.dropFirst())
        guard let weeksIndex = rest.firstIndex(where: { $0.contains("周") && $0.contains(where: \.isNumber) }) else {
            return fallback
        }
        let before = Array(rest.prefix(weeksIndex))
        let after = Array(rest.dropFirst(weeksIndex + 1))
        var location = ""
        var teacher = ""
        if before.count >= 2 {
            location = before[0]
            teacher = before.dropFirst().joined(separator: " ")
        } else if before.count == 1 {
            location = before[0]
        }
        let hoursType = after.first(where: { $0.contains("学时") }) ?? after.first ?? ""
        return (location, teacher, rest[weeksIndex], hoursType)
    }

    static func parseScores(_ html: String) -> ScoreResult {
        var yearOptions: [YearOption] = []
        var scores: [ScoreItem] = []
        guard let doc = try? SwiftSoup.parse(html) else { return ScoreResult() }
        if let yearSelect = try? doc.select("select[name=year]").first() {
            for opt in (try? yearSelect.select("option").array()) ?? [] {
                let value = ((try? opt.val()) ?? "").trimmingCharacters(in: .whitespaces)
                let label = ((try? opt.text()) ?? "").trimmingCharacters(in: .whitespaces)
                if !value.isEmpty { yearOptions.append(YearOption(value: value, label: label)) }
            }
        }
        guard let table = try? doc.select("table.datalist").first() else {
            return ScoreResult(scores: scores, yearOptions: yearOptions)
        }
        let trList = (try? table.select("tr").array()) ?? []
        guard trList.count > 1 else { return ScoreResult(scores: scores, yearOptions: yearOptions) }
        let headers = ((try? trList[0].select("th").array()) ?? []).map { ((try? $0.text()) ?? "").trimmingCharacters(in: .whitespaces) }
        func col(_ name: String) -> Int { headers.firstIndex(of: name) ?? -1 }
        let colYear = col("学年"), colTerm = col("学期"), colCode = col("课程号"), colName = col("课程名")
        let colSeq = col("课序号"), colGroup = col("课组"), colTotal = col("总评"), colCredit = col("学分")
        let colHours = col("学时"), colProp = col("选课属性"), colRemark = col("备注"), colExamType = col("考试性质"), colPassMark = col("及格标志")
        let passGradeTexts: Set<String> = ["优秀", "良好", "中等", "及格", "合格", "通过", "免修", "免听", "免考"]
        let failGradeTexts: Set<String> = ["不及格", "不合格", "不通过"]
        for i in 1..<trList.count {
            let tds = (try? trList[i].select("td").array()) ?? []
            if tds.isEmpty { continue }
            func getTd(_ index: Int) -> String { (index >= 0 && index < tds.count) ? text(tds, index) : "" }
            let rawScore = getTd(colTotal)
            let passMark = getTd(colPassMark)
            let numScore = Double(rawScore)
            var passed = false
            var pending = false
            if let numScore {
                passed = numScore >= 60
            } else if !passMark.isEmpty {
                passed = !passMark.contains("不") && passMark != "不及格"
            } else if passGradeTexts.contains(rawScore) {
                passed = true
            } else if failGradeTexts.contains(rawScore) {
                passed = false
            } else {
                pending = true
            }
            scores.append(
                ScoreItem(
                    year: getTd(colYear), term: getTd(colTerm), courseId: getTd(colCode), courseName: getTd(colName),
                    courseSeq: getTd(colSeq), courseGroup: getTd(colGroup), score: rawScore,
                    credit: Double(getTd(colCredit)) ?? 0, hours: Int(getTd(colHours)) ?? 0,
                    property: getTd(colProp), remark: getTd(colRemark), examType: getTd(colExamType),
                    passMark: passMark, passed: passed, pending: pending
                )
            )
        }
        return ScoreResult(scores: scores, yearOptions: yearOptions)
    }

    struct ExamPagination: Equatable {
        let total: Int
        let current: Int
        let pages: Int
    }

    struct ExamPage {
        let exams: [ExamItem]
        let pagination: ExamPagination?
    }

    static func isExamPager(_ text: String) -> Bool {
        text.range(of: #"每\s*页\s*显\s*示"#, options: .regularExpression) != nil
    }

    static func parseExamHistoryPage(_ html: String) -> ExamPage? {
        guard !isLoginPage(html), let doc = try? SwiftSoup.parse(html),
              (try? doc.title()) != "提示信息" else { return nil }
        let pattern = #"共\s*(\d+)\s*条[，,]?\s*(\d+)\s*/\s*(\d+)\s*页"#
        let empty = #"^(?:暂无(?:考试(?:安排|记录)?|数据|记录)?|没有(?:考试(?:安排|记录)?|数据|记录)|无(?:考试(?:安排|记录)?|数据|记录)|未查询到(?:考试(?:安排|记录)?|数据|记录))[！!。]?$"#
        var pagination: ExamPagination?
        for summary in (try? doc.select(".classicLookSummary, .Summary").array()) ?? [] {
            guard let values = (try? summary.text())?.captureGroups(pattern) else { continue }
            guard let total = Int(values[0]), let current = Int(values[1]), let pages = Int(values[2]) else { return nil }
            let next = ExamPagination(total: total, current: current, pages: pages)
            if let old = pagination, old != next { return nil }
            pagination = next
        }
        for table in (try? doc.select("table").array()) ?? [] {
            // Skip rows belonging to nested pagination or layout tables.
            let rows = ((try? table.select("tr").array()) ?? []).filter {
                $0.parents().array().first(where: { $0.tagName() == "table" }) === table
            }
            for (index, row) in rows.enumerated() {
                let headers = row.children().array().filter { $0.tagName() == "th" }.map { (try? $0.text()) ?? "" }
                func column(_ names: String...) -> Int {
                    headers.firstIndex { header in names.contains { header.contains($0) } } ?? -1
                }
                let code = column("课程号", "课程代码"), name = column("课程名")
                let time = column("考试时间"), location = column("考试地点", "考场"), prop = column("考试性质")
                guard [code, name, time, location].allSatisfy({ $0 >= 0 }) else { continue }
                let required = [code, name, time, location, prop].max()!
                var exams: [ExamItem] = []
                for tr in rows.dropFirst(index + 1) {
                    let cells = tr.children().array().filter { $0.tagName() == "td" }
                    let paging = ((try? tr.className()) ?? "").contains("PagingTag") || cells.contains {
                        let cls = (try? $0.className()) ?? ""
                        return cls.contains("PagingTag") || cls.contains("Summary")
                    }
                    if paging || cells.isEmpty { continue }
                    let text = (try? tr.text()) ?? ""
                    if isExamPager(text) || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { continue }
                    if cells.count <= required {
                        if cells.count == 1 && text.range(of: empty, options: .regularExpression) != nil { continue }
                        return nil
                    }
                    func cell(_ col: Int) -> String {
                        col < 0 ? "" : ((try? cells[col].text()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    }
                    let id = cell(code), course = cell(name)
                    guard !id.isEmpty || !course.isEmpty else { return nil }
                    var item = ExamItem(courseId: id, courseName: course, time: cell(time), location: cell(location), property: cell(prop).ifEmpty("正常考试"))
                    refreshCountdown(&item)
                    exams.append(item)
                }
                return ExamPage(exams: exams, pagination: pagination)
            }
        }
        if pagination?.total == 0 && ((try? doc.title()) ?? "").contains("考试安排") {
            return ExamPage(exams: [], pagination: pagination)
        }
        return nil
    }

    static func parseExams(_ html: String) -> [ExamItem] {
        parseExamHistoryPage(html)?.exams ?? []
    }

    // Only return a complete history. The caller commits after this function succeeds.
    static func fetchCompleteExamHistory(readPage: (Int) async throws -> String) async throws -> [ExamItem] {
        func failure(_ message: String) -> AcademicError { .message(message + L10n.t("，已保留本地考试历史", ". Local exam history was kept.")) }
        func read(_ number: Int) async throws -> (ExamPage, ExamPagination) {
            let html = try await readPage(number)
            if isLoginPage(html) { throw AcademicError.sessionExpired }
            guard let page = parseExamHistoryPage(html), let pagination = page.pagination else {
                throw failure(L10n.t("第 \(number) 页考试记录或分页信息无法识别", "Exam records or pagination on page \(number) could not be read"))
            }
            return (page, pagination)
        }
        let (first, scope) = try await read(1)
        var history = first.exams
        if scope.total == 0 && history.isEmpty &&
            ((scope.current == 0 && scope.pages == 0) || (scope.current == 1 && scope.pages == 1)) { return history }
        guard scope.current == 1, (1...10_000).contains(scope.total), (1...100).contains(scope.pages),
              scope.pages <= scope.total, !history.isEmpty, history.count <= scope.total else {
            throw failure(L10n.t("全部考试分页信息与记录不一致", "All Exams pagination does not match the records"))
        }
        func key(_ exam: ExamItem) -> [String] { [exam.courseId, exam.courseName, exam.time, exam.location, exam.property] }
        var seen = Set(history.map(key))
        if scope.pages > 1 {
            for number in 2...scope.pages {
                let (page, metadata) = try await read(number)
                guard metadata.current == number, metadata.total == scope.total, metadata.pages == scope.pages,
                      !page.exams.isEmpty, history.count + page.exams.count <= scope.total else {
                    throw failure(L10n.t("全部考试分页在读取过程中发生变化", "All Exams pagination changed while reading"))
                }
                let keys = page.exams.map(key)
                guard !keys.contains(where: seen.contains) else { throw failure(L10n.t("全部考试返回重复或重叠分页", "All Exams returned duplicate or overlapping pages")) }
                seen.formUnion(keys)
                history.append(contentsOf: page.exams)
            }
        }
        guard history.count == scope.total else { throw failure(L10n.t("全部考试记录数与声明总数不一致", "All Exams record count does not match the declared total")) }
        return history
    }

    static func examHours(_ text: String) -> (start: String, end: String)? {
        guard let fields = text.captureGroups(#"(\d{1,2})[:：](\d{2})\s*(?:[-–—~～]+|至|to)\s*(\d{1,2})[:：](\d{2})"#),
              fields.count == 4, let h = Int(fields[0]), let m = Int(fields[1]),
              let eh = Int(fields[2]), let em = Int(fields[3]),
              h < 24, eh < 24, m < 60, em < 60, h * 60 + m < eh * 60 + em else { return nil }
        return (String(format: "%02d:%02d", h, m), String(format: "%02d:%02d", eh, em))
    }

    static func refreshCountdown(_ item: inout ExamItem, now: Date = Date()) {
        guard let date = parseExamDate(item.time) else {
            item.isUpcoming = true
            item.isFinished = false
            return
        }
        let today = Calendar.current.startOfDay(for: now)
        let examDay = Calendar.current.startOfDay(for: date)
        let days = Calendar.current.dateComponents([.day], from: today, to: examDay).day ?? 0
        item.countdownDays = days
        let time = Calendar.current.dateComponents([.hour, .minute], from: now)
        let clock = String(format: "%02d:%02d", time.hour ?? 0, time.minute ?? 0)
        item.isFinished = days < 0 || (days == 0 && (examHours(item.time).map { $0.end <= clock } ?? false))
        item.isUpcoming = !item.isFinished
    }

    static func parseExamDate(_ text: String) -> Date? {
        guard let groups = text.captureGroups(#"(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})"#), groups.count >= 3 else { return nil }
        var comps = DateComponents()
        comps.year = Int(groups[0]); comps.month = Int(groups[1]); comps.day = Int(groups[2])
        return Calendar.current.date(from: comps)
    }

    static func parseCurriculumPlan(_ html: String) -> CurriculumPlanResult {
        guard let doc = try? SwiftSoup.parse(html) else { return CurriculumPlanResult() }
        var groups: [CurriculumGroup] = []
        let optionPattern = #"^(.*?)\s+选课属性\s*[：:]\s*(.*?)?\s*学分要求\s*[=：:]\s*([\d.]+)\s*门数要求\s*[=：:]\s*(\d+)"#
        let selects = (try? doc.select("select#syt12, select[id^=syt], select[name=syt]").array()) ?? []
        for select in selects {
            for opt in (try? select.select("option").array()) ?? [] {
                let textValue = ((try? opt.text()) ?? "").trimmingCharacters(in: .whitespaces)
                guard let groupsMatch = textValue.captureGroups(optionPattern), groupsMatch.count >= 4 else { continue }
                let id = ((try? opt.val()) ?? "").trimmingCharacters(in: .whitespaces)
                groups.append(
                    CurriculumGroup(
                        id: id,
                        name: groupsMatch[0].trimmingCharacters(in: .whitespaces),
                        property: groupsMatch[1].trimmingCharacters(in: .whitespaces).ifEmpty("必修"),
                        requiredCredits: Double(groupsMatch[2]) ?? 0,
                        requiredCourses: Int(groupsMatch[3]) ?? 0,
                        courses: []
                    )
                )
            }
        }
        let detail = (try? doc.select("table#output_ctx").first()) ?? (try? doc.select("table.output_ctx").first())
        if let detail {
            var currentGroup = ""
            var colCode = 0, colName = 1, colCredit = 3, colHours = 4, colGroup = 6
            for tr in (try? detail.select("tr").array()) ?? [] {
                let ths = (try? tr.select("th").array()) ?? []
                if !ths.isEmpty {
                    let headers = ths.map { ((try? $0.text()) ?? "").trimmingCharacters(in: .whitespaces) }
                    if headers.contains(where: { $0.contains("课程号") || $0.contains("课程名") }) {
                        colCode = headers.firstIndex { $0.contains("课程号") || $0.contains("课程代码") } ?? colCode
                        colName = headers.firstIndex { $0.contains("课程名") } ?? colName
                        colCredit = headers.firstIndex { $0.contains("学分") } ?? colCredit
                        colHours = headers.firstIndex { $0.contains("学时") } ?? colHours
                        colGroup = headers.firstIndex { $0 == "课组" } ?? colGroup
                    } else if ths.count == 1, headers[0].contains("课组") {
                        currentGroup = headers[0].replacingOccurrences(of: #".*课组[：:]\s*"#, with: "", options: .regularExpression)
                    }
                    continue
                }
                let tds = (try? tr.select("td").array()) ?? []
                if tds.count < 4 { continue }
                let rowName = (0..<tds.count).contains(colGroup) ? text(tds, colGroup) : ""
                let groupName = rowName.isEmpty ? currentGroup : rowName
                let href = (0..<tds.count).contains(colGroup) ? ((try? tds[colGroup].select("a[href]").first()?.attr("href")) ?? "") : ""
                let sgid = href.captureGroups(#"[?&]sgid=([^&#]+)"#)?.first ?? ""
                let course = PlanCourseDetail(
                    code: text(tds, colCode),
                    name: text(tds, colName),
                    credit: Double(text(tds, colCredit)) ?? 0,
                    hours: Int(text(tds, colHours)) ?? 0,
                    property: ""
                )
                guard !course.code.isEmpty, !course.name.isEmpty else { continue }
                let matches = groups.indices.filter { index in
                    if !sgid.isEmpty { return groups[index].id == sgid }
                    return !groupName.isEmpty && groups[index].name.filter { !$0.isWhitespace } == groupName.filter { !$0.isWhitespace }
                }
                if matches.count == 1 {
                    groups[matches[0]].courses.append(course)
                } else {
                    let label = groupName.isEmpty ? (sgid.isEmpty ? "未归类课程" : "课组 " + sgid) : groupName
                    let key = sgid.isEmpty ? label : sgid
                    if let i=groups.firstIndex(where: { $0.requirementsKnown == false && ($0.id.isEmpty ? $0.name : $0.id) == key }) {
                        groups[i].courses.append(course)
                    } else {
                        groups.append(CurriculumGroup(id: sgid, name: label, property: "", requiredCredits: 0, requiredCourses: 0, courses: [course], requirementsKnown: false))
                    }
                }
            }
        }
        let total = groups.first { ["总计", "合计", "全部课程", "毕业要求", "培养方案总计"].contains($0.name) }?.requiredCredits
        return CurriculumPlanResult(groups: groups, totalRequiredCredits: total)
    }

    static func parseClassroomOptions(_ html: String) -> ClassroomQueryOptions {
        guard let doc = try? SwiftSoup.parse(html) else { return ClassroomQueryOptions() }
        func options(_ name: String) -> [ClassroomOption] {
            guard let select = try? doc.select("select[name=\(name)]").first() else { return [] }
            return ((try? select.select("option").array()) ?? []).compactMap { opt in
                let value = ((try? opt.val()) ?? "").trimmingCharacters(in: .whitespaces)
                let label = ((try? opt.text()) ?? "").trimmingCharacters(in: .whitespaces)
                return value.isEmpty ? nil : ClassroomOption(value: value, label: label)
            }
        }
        return ClassroomQueryOptions(areas: options("aid"), buildings: options("buildingid"), weeks: options("whichweek"), days: options("week"))
    }

    static func parseClassroomDay(_ html: String, day: Int) -> [ClassroomRoom] {
        guard let doc = try? SwiftSoup.parse(html) else { return [] }
        var rooms: [ClassroomRoom] = []
        let rows = (try? doc.select("table tr").array()) ?? []
        for tr in rows {
            let tds = (try? tr.select("td").array()) ?? []
            guard tds.count >= 2 else { continue }
            let name = text(tds, 0)
            if name.isEmpty || name.contains("教室") { continue }
            var occupancy: [ClassroomOccupancy] = []
            for (idx, td) in tds.dropFirst().enumerated() {
                let htmlCell = (try? td.html()) ?? ""
                let bg = ((try? td.attr("bgcolor")) ?? "") + htmlCell
                if bg.lowercased().contains("ff0000") || htmlCell.contains("课程") {
                    occupancy.append(ClassroomOccupancy(day: day, start: idx + 1, span: 1, type: "course"))
                } else if bg.lowercased().contains("ff6600") {
                    occupancy.append(ClassroomOccupancy(day: day, start: idx + 1, span: 1, type: "exam"))
                } else if bg.lowercased().contains("006600") || !((try? td.text()) ?? "").trimmingCharacters(in: .whitespaces).isEmpty {
                    occupancy.append(ClassroomOccupancy(day: day, start: idx + 1, span: 1, type: "occupied"))
                }
            }
            rooms.append(ClassroomRoom(name: name, occupancy: occupancy))
        }
        return rooms
    }

    static func freeSlots(rooms: [ClassroomRoom], day: Int, minSpan: Int = 2) -> [FreeClassroomSlot] {
        var result: [FreeClassroomSlot] = []
        for room in rooms {
            let busy = Set(room.occupancy.filter { $0.day == day }.flatMap { occ in (occ.start..<(occ.start + occ.span)) })
            var start: Int?
            for period in 1...12 {
                if !busy.contains(period) {
                    if start == nil { start = period }
                } else if let s = start {
                    let span = period - s
                    if span >= minSpan { result.append(FreeClassroomSlot(room: room.name, day: day, start: s, span: span)) }
                    start = nil
                }
            }
            if let s = start {
                let span = 13 - s
                if span >= minSpan { result.append(FreeClassroomSlot(room: room.name, day: day, start: s, span: span)) }
            }
        }
        return result
    }

    static func parseCourseList(_ html: String) -> [CourseSearchItem] {
        guard let doc = try? SwiftSoup.parse(html) else { return [] }
        var items: [CourseSearchItem] = []
        for tr in (try? doc.select("table tr").array()) ?? [] {
            let tds = (try? tr.select("td").array()) ?? []
            if tds.count < 4 { continue }
            let name = text(tds, 1)
            if name.isEmpty || name.contains("课程名") { continue }
            items.append(CourseSearchItem(courseId: text(tds, 0), courseSeq: tds.count > 2 ? text(tds, 2) : "", courseName: name, teacher: tds.count > 3 ? text(tds, 3) : "", credit: tds.count > 4 ? text(tds, 4) : "", college: tds.count > 5 ? text(tds, 5) : ""))
        }
        return items
    }

    static func parseCalendarInfo(_ html: String) -> CalendarInfo {
        var info = CalendarInfo()
        if let week = html.firstMatch(#"第\s*(\d+)\s*周"#) ?? html.firstMatch(#"curweek[^>]*>\s*(\d+)"#) {
            info.currentWeek = Int(week)
        }
        guard let doc = try? SwiftSoup.parse(html) else { return info }
        if let wrapper = try? doc.select("#textwrapper").first() {
            let text = ((try? wrapper.text()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            if !text.isEmpty {
                info.notices.append(NoticeItem(id: String(text.hashValue), title: "教学运行公告", content: text, date: ""))
            }
        }
        return info
    }

    static func parseTeachingWeek(_ html: String) -> Int? {
        if let week = html.firstMatch(#"第\s*(\d+)\s*教学周"#) ?? html.firstMatch(#"当前周[：:]\s*(\d+)"#) {
            return Int(week)
        }
        return parseCalendarInfo(html).currentWeek
    }

    static func parseEvaluationTasks(_ html: String) -> [EvaluationTask] {
        guard let doc = try? SwiftSoup.parse(html) else { return [] }
        var tasks: [EvaluationTask] = []
        for tr in (try? doc.select("table.infolist_tab tr, table tr").array()) ?? [] {
            let tds = (try? tr.select("td").array()) ?? []
            if tds.count < 3 { continue }
            let name = text(tds, 0)
            if name.isEmpty || name.contains("课程") { continue }
            let status = text(tds, min(2, tds.count - 1))
            let link = (try? tr.select("a").first()?.attr("href")) ?? ""
            tasks.append(EvaluationTask(id: name + status, courseName: name, teacher: text(tds, 1), status: status, url: link, resultUrl: "", completed: status.contains("已评")))
        }
        return tasks
    }

    private static func text(_ tds: [Element], _ index: Int) -> String {
        guard index < tds.count else { return "" }
        return ((try? tds[index].text()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func decodeEntities(_ text: String) -> String {
        text.replacingOccurrences(of: "&nbsp;", with: " ")
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
    }
}

enum PortalParsers {
    static func parseList(_ html: String, column: String) -> [PortalListItem] {
        guard let doc = try? SwiftSoup.parse(html) else { return [] }
        var items: [PortalListItem] = []
        for li in (try? doc.select("li").array()) ?? [] {
            guard let a = try? li.select("a").first() else { continue }
            let title = ((try? a.text()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let href = (try? a.attr("href")) ?? ""
            if title.isEmpty || href.isEmpty { continue }
            let date = ((try? li.select("span").first()?.text()) ?? "").trimmingCharacters(in: .whitespaces)
            let articleId = href.firstMatch(#"articleId=(\d+)"#) ?? ""
            items.append(PortalListItem(articleId: articleId, columnId: "", title: title, date: date, href: href, external: href.contains("news.hrbust.edu.cn"), column: column))
        }
        return items
    }

    static func parseArticle(_ html: String, sourceUrl: String) -> PortalArticle {
        guard let doc = try? SwiftSoup.parse(html) else {
            return PortalArticle(title: "", date: "", body: html, attachments: [], sourceUrl: sourceUrl)
        }
        let title = ((try? doc.select("h1, .title, #title").first()?.text()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let bodyEl = (try? doc.select("#thirdcontent, #article, .content").first()) ?? doc.body()
        let body = ((try? bodyEl?.text()) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        var attachments: [PortalAttachment] = []
        for a in (try? doc.select("a").array()) ?? [] {
            let href = (try? a.attr("href")) ?? ""
            if href.range(of: #"\.(pdf|docx?|xlsx?|pptx?|zip|rar)(\?.*)?$"#, options: [.regularExpression, .caseInsensitive]) != nil {
                attachments.append(PortalAttachment(name: ((try? a.text()) ?? href), href: href))
            }
        }
        return PortalArticle(title: title, date: "", body: body, attachments: attachments, sourceUrl: sourceUrl)
    }
}

extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
    func ifEmpty(_ fallback: String) -> String { isEmpty ? fallback : self }

    func captureGroups(_ pattern: String) -> [String]? {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else { return nil }
        let range = NSRange(startIndex..., in: self)
        guard let match = regex.firstMatch(in: self, range: range) else { return nil }
        var groups: [String] = []
        for i in 1..<match.numberOfRanges {
            if let r = Range(match.range(at: i), in: self) {
                groups.append(String(self[r]))
            } else {
                groups.append("")
            }
        }
        return groups
    }
}
