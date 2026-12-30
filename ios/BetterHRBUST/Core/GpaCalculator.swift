import Foundation

enum GpaCalculator {
    static let degreeGpaThreshold = 1.5
    static let earlyGradGpaThreshold = 4.0
    static let riskDowngradeCredits = 15.0
    static let riskExpelCredits = 25.0
    static let recommendRetakeLimit = 2
    static let earnedCreditsRequiredOnly = false
    static var statsScopeNote: String {
        L10n.t(
            "学位绩点：学业课 + E 类最高 1 门 + 剩余 A–E 类最高 1 门；风险按必修课统计；推免按适用学院细则核对",
            "Degree GPA: academic courses + highest Category E + highest remaining Category A–E; risk counts required courses only; Postgraduate Recommendation follows the applicable college policy"
        )
    }

    private static let levelGpa: [String: Double] = [
        "优秀": 4.5, "优": 4.5, "良好": 3.5, "良": 3.5, "中等": 2.5, "中": 2.5,
        "及格": 1.5, "合格": 1.5, "及格线": 1.5, "不及格": 0, "不合格": 0, "不通过": 0
    ]
    private static let levelScore: [String: Double] = [
        "优秀": 95, "优": 95, "良好": 85, "良": 85, "中等": 75, "中": 75,
        "及格": 65, "合格": 65, "及格线": 65, "不及格": 0, "不合格": 0, "不通过": 0
    ]
    private static let retakeKeywords = ["补考", "重修", "重考", "清考"]

    struct ScoreValue {
        var numeric: Double?
        var gradePoint: Double
        var estimated: Double?
    }

    static func round1(_ value: Double) -> Double { (value * 10).rounded() / 10 }
    static func round2(_ value: Double) -> Double { (value * 100).rounded() / 100 }

    static func parseScoreValue(_ raw: String?) -> ScoreValue {
        let text = raw?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if text.isEmpty { return ScoreValue(numeric: nil, gradePoint: 0, estimated: nil) }
        if text.range(of: #"^[0-9]+(?:\.[0-9]+)?$"#, options: .regularExpression) != nil, let num = Double(text), (0...100).contains(num) {
            let gp = num >= 60 ? min(5.0, (num - 50) / 10) : 0
            return ScoreValue(numeric: num, gradePoint: gp, estimated: num)
        }
        let key = text.replacingOccurrences(of: "\\s", with: "", options: .regularExpression)
        if let gp = levelGpa[key] {
            return ScoreValue(numeric: nil, gradePoint: gp, estimated: levelScore[key])
        }
        return ScoreValue(numeric: nil, gradePoint: 0, estimated: nil)
    }

    static func gradePoint(_ raw: String?) -> Double { parseScoreValue(raw).gradePoint }
    static func hasGradedScore(_ item: ScoreItem) -> Bool { !item.pending && parseScoreValue(item.score).estimated != nil }
    static func hasGradedCredit(_ item: ScoreItem) -> Bool { item.credit.isFinite && item.credit > 0 && hasGradedScore(item) }

    static func resolveProperty(_ property: String?) -> String {
        let p = property?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if p.isEmpty { return "other" }
        if p.contains("必修") { return "required" }
        if p.contains("任选") || p.contains("公选") || p.contains("通识") { return "elective" }
        if p.contains("限选") || p.contains("选") { return "limited" }
        return "other"
    }

    static func isRequired(_ property: String?) -> Bool { resolveProperty(property) == "required" }
    static func isElective(_ property: String?) -> Bool { resolveProperty(property) == "elective" }
    static func isDegreeCourse(_ property: String?) -> Bool {
        let p = resolveProperty(property)
        return p == "required" || p == "limited"
    }

    static func courseKey(_ item: ScoreItem) -> String {
        let id = item.courseId.trimmingCharacters(in: .whitespaces)
        return id.isEmpty ? item.courseName : id
    }

    static func isRetakeRecord(_ item: ScoreItem) -> Bool {
        let text = item.examType + item.remark
        return retakeKeywords.contains { text.contains($0) }
    }

    static func dedupeScores(_ scores: [ScoreItem]) -> [DedupedScore] {
        var order: [String] = []
        var groups: [String: [ScoreItem]] = [:]
        for item in scores {
            let key = courseKey(item)
            if key.isEmpty { continue }
            if groups[key] == nil {
                groups[key] = []
                order.append(key)
            }
            groups[key]?.append(item)
        }
        return order.map { key in
            let items = Array(Set(groups[key] ?? []).sorted { $0.id < $1.id })
            let unique = groups[key] ?? []
            let best = unique.sorted {
                if $0.pending != $1.pending { return !$0.pending }
                if $0.passed != $1.passed { return $0.passed && !$1.passed }
                return (parseScoreValue($0.score).estimated ?? -Double.infinity) > (parseScoreValue($1.score).estimated ?? -Double.infinity)
            }.first!
            let terms = Set(unique.map { "\($0.year)-\($0.term)" })
            let retake = unique.contains(where: isRetakeRecord) || terms.count > 1
            _ = items
            return DedupedScore(item: best, recordCount: unique.count, isRetake: retake, gradePoint: parseScoreValue(best.score).gradePoint)
        }
    }

    static func semesterSortKey(year: String?, term: String?) -> Int {
        let yearNum = Int((year ?? "").firstMatch(#"\d{4}"#) ?? "") ?? 0
        let key = (term ?? "").trimmingCharacters(in: .whitespaces).replacingOccurrences(of: " ", with: "")
        let rank: [String: Int] = ["春": 0, "春季": 0, "1": 0, "夏": 1, "夏季": 1, "秋": 2, "秋季": 2, "2": 2]
        return yearNum * 10 + (rank[key] ?? 3)
    }

    static func semesterLabel(year: String?, term: String?) -> String {
        [year, term].compactMap { $0?.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: " ")
    }

    private static func electiveCategory(_ item: ScoreItem) -> Character? {
        if isRequired(item.property) || item.courseGroup.contains("专业") { return nil }
        let text = "\(item.courseGroup) \(item.property) \(isElective(item.property) ? item.courseName : "")".uppercased()
        guard let match = text.firstMatch(#"([ABCDE])\s*类|[（(]([ABCDE])[）)]"#) else { return nil }
        return match.first
    }

    static func degreeCourses(_ scores: [ScoreItem]) -> [ScoreItem] {
        selectDegreeCourses(dedupeScores(scores))
    }

    private static func selectDegreeCourses(_ deduped: [DedupedScore]) -> [ScoreItem] {
        let courses = deduped.map(\.item).filter { $0.credit > 0 }
        let electives = courses.filter { electiveCategory($0) != nil }
        func ranking(_ a: ScoreItem, _ b: ScoreItem) -> Bool {
            let ea = hasGradedScore(a) ? (parseScoreValue(a.score).estimated ?? -Double.infinity) : -Double.infinity
            let eb = hasGradedScore(b) ? (parseScoreValue(b.score).estimated ?? -Double.infinity) : -Double.infinity
            if ea != eb { return ea > eb }
            return a.courseId < b.courseId
        }
        let academic = courses.filter { electiveCategory($0) == nil && (isDegreeCourse($0.property) || $0.courseGroup.contains("专业")) }
        let firstE = electives.filter { electiveCategory($0) == "E" }.sorted(by: ranking).first
        let second: ScoreItem? = firstE == nil ? nil : electives.filter { $0.id != firstE?.id }.sorted(by: ranking).first
        return academic + [firstE, second].compactMap { $0 }
    }

    private struct WeightedResult {
        var creditSum: Double
        var gpa: Double
        var weightedAvg: Double
        var excCount: Int
        var gradedCount: Int
    }

    private static func calcWeighted(_ courses: [ScoreItem]) -> WeightedResult {
        var creditSum = 0.0, scoreWeight = 0.0, gpaWeight = 0.0, excCount = 0, gradedCount = 0
        for item in courses {
            let cr = item.credit
            if !hasGradedCredit(item) { continue }
            let value = parseScoreValue(item.score)
            guard let estimated = value.estimated else { continue }
            gradedCount += 1
            creditSum += cr
            scoreWeight += estimated * cr
            gpaWeight += value.gradePoint * cr
            if let numeric = value.numeric {
                if numeric >= 90 { excCount += 1 }
            } else if value.gradePoint >= 4.5 {
                excCount += 1
            }
        }
        return WeightedResult(
            creditSum: creditSum,
            gpa: creditSum > 0 ? round2(gpaWeight / creditSum) : 0,
            weightedAvg: creditSum > 0 ? round1(scoreWeight / creditSum) : 0,
            excCount: excCount, gradedCount: gradedCount
        )
    }

    static func buildStats(_ scores: [ScoreItem], profile: PersonalInfo? = nil) -> ScoreStats {
        let deduped = dedupeScores(scores)
        let requiredRecords = deduped.filter { isRequired($0.item.property) && $0.item.credit > 0 }
        let requiredCourses = requiredRecords.map(\.item)
        let totalCredits = round1(requiredCourses.reduce(0) { $0 + $1.credit })
        let earnedCredits = round1(requiredCourses.filter { $0.passed && !$0.pending }.reduce(0) { $0 + $1.credit })
        let failedCourses = requiredCourses.filter { !$0.passed && !$0.pending }
        let failedCredits = round1(failedCourses.reduce(0) { $0 + $1.credit })
        let overall = calcWeighted(requiredCourses)
        let selectedDegree = selectDegreeCourses(deduped)
        let degreeWeight = calcWeighted(selectedDegree)
        let degreeAllPassed = !selectedDegree.isEmpty && selectedDegree.allSatisfy(\.passed)
        let degreeGraded = selectedDegree.filter(hasGradedCredit)
        let degreeCredits = degreeGraded.reduce(0) { $0 + $1.credit }
        let degreeRawGpa = degreeCredits > 0 ? degreeGraded.reduce(0.0) { $0 + max($1.credit, 0) * gradePoint($1.score) } / degreeCredits : 0
        let degreeQualified = degreeCredits > 0 && degreeRawGpa >= degreeGpaThreshold
        let riskLevel: String
        if failedCredits > riskExpelCredits { riskLevel = "expel" }
        else if failedCredits > riskDowngradeCredits { riskLevel = "downgrade" }
        else { riskLevel = "none" }
        let riskLabel = riskLevel == "expel"
            ? L10n.t("退学风险", "Dismissal Risk")
            : (riskLevel == "downgrade" ? L10n.t("留降级风险", "Probation Risk") : L10n.t("正常", "Normal"))
        let riskDescription: String
        switch riskLevel {
        case "expel":
            riskDescription = L10n.isEnglish
                ? "Cumulative failed credits (\(failedCredits)) exceed the dismissal threshold (\(Int(riskExpelCredits)))."
                : "累计挂科 \(failedCredits) 学分，已超过 \(Int(riskExpelCredits)) 学分退学警戒线"
        case "downgrade":
            riskDescription = L10n.isEnglish
                ? "Cumulative failed credits (\(failedCredits)) exceed the probation threshold (\(Int(riskDowngradeCredits)))."
                : "累计挂科 \(failedCredits) 学分，已超过 \(Int(riskDowngradeCredits)) 学分留降级警戒线"
        default:
            riskDescription = L10n.isEnglish
                ? "Cumulative failed credits (\(failedCredits)) are below the probation threshold (\(Int(riskDowngradeCredits)))."
                : "累计挂科 \(failedCredits) 学分，未触及 \(Int(riskDowngradeCredits)) 学分留降级警戒线"
        }
        return ScoreStats(
            gpa: overall.gpa,
            weightedAvg: overall.weightedAvg,
            totalCredits: totalCredits,
            earnedCredits: earnedCredits,
            failedCount: failedCourses.count,
            excellentRate: overall.gradedCount > 0 ? (Double(overall.excCount) * 100 / Double(overall.gradedCount)).rounded() : 0,
            failedCredits: failedCredits,
            courseCount: requiredCourses.count,
            rawCourseCount: scores.count,
            dedupedCount: deduped.count,
            retakeCount: deduped.filter { $0.isRetake && $0.item.credit > 0 }.count,
            degree: DegreeStats(
                gpa: degreeWeight.gpa,
                courseCount: selectedDegree.count,
                requiredCredits: round1(selectedDegree.reduce(0) { $0 + $1.credit }),
                earnedCredits: round1(selectedDegree.filter { $0.passed && !$0.pending }.reduce(0) { $0 + $1.credit }),
                allPassed: degreeAllPassed,
                threshold: degreeGpaThreshold,
                qualified: degreeQualified, gpaAvailable: degreeWeight.creditSum > 0
            ),
            recommend: RecommendAcademicStatus.build(scores, profile: profile),
            risk: RiskStats(
                failedCredits: failedCredits,
                downgradeLine: riskDowngradeCredits,
                expelLine: riskExpelCredits,
                level: riskLevel,
                label: riskLabel,
                description: riskDescription
            ),
            earlyGraduation: EarlyGradStats(gpa: overall.gpa, threshold: earlyGradGpaThreshold, qualified: overall.creditSum > 0 && overall.gpa >= earlyGradGpaThreshold),
            gpaAvailable: overall.creditSum > 0,
            gradedCourseCount: overall.gradedCount,
            gradedCredits: round1(overall.creditSum)
        )
    }

    static func isProfessionalElectiveGroup(_ group: CurriculumGroup) -> Bool {
        group.name.range(of: #"专业(?:方向)?(?:选修|限选)"#, options: .regularExpression) != nil
    }

    static func computeCreditsProgress(scores: [ScoreItem], groups: [CurriculumGroup], requiredOnly: Bool = earnedCreditsRequiredOnly, planTotalCredits: Double? = nil) -> CreditsProgress {
        let deduped = dedupeScores(scores)
        let eligible = deduped.map(\.item).filter { $0.passed && (!requiredOnly || isRequired($0.property)) }
        var matched = Set<String>()
        var categories: [CreditCategory] = []
        if !groups.isEmpty {
            var seen = Set<String>()
            for g in groups {
                let key = g.id.isEmpty ? g.name : g.id
                if !seen.insert(key).inserted { continue }
                var earned = 0.0
                for s in eligible {
                    let ck = courseKey(s)
                    if matched.contains(ck) { continue }
                    let inGroup = g.courses.contains { $0.code == s.courseId || $0.name == s.courseName }
                    let groupName = s.courseGroup
                    let nameMatch = !groupName.isEmpty && (
                        g.name.contains(groupName) || groupName.contains(g.name) ||
                        (g.name.count >= 3 && groupName.count >= 3 && g.name.prefix(3) == groupName.prefix(3))
                    )
                    if inGroup || nameMatch {
                        earned += s.credit
                        matched.insert(ck)
                    }
                }
                categories.append(CreditCategory(name: g.name, property: g.property, required: round1(g.requiredCredits), earned: round1(earned)))
            }
        } else {
            var groupMap: [(String, Double)] = []
            for s in eligible {
                let grp = s.courseGroup.isEmpty ? "其它" : s.courseGroup
                if let idx = groupMap.firstIndex(where: { $0.0 == grp }) {
                    groupMap[idx].1 += s.credit
                } else {
                    groupMap.append((grp, s.credit))
                }
                matched.insert(courseKey(s))
            }
            for (name, cr) in groupMap {
                categories.append(CreditCategory(name: name, property: "必修", required: 0, earned: round1(cr)))
            }
        }
        var leftover = 0.0
        for s in eligible where !matched.contains(courseKey(s)) {
            leftover += s.credit
        }
        if leftover > 0 {
            categories.append(CreditCategory(name: groups.isEmpty ? "其它课程" : "方案外课程（通识选修 / 实践拓展）", property: "任选", required: 0, earned: round1(leftover)))
        }
        let earnedTotal = round1(categories.reduce(0) { $0 + $1.earned })
        let requiredTotalRaw = round1(categories.reduce(0) { $0 + $1.required })
        let summary = groups.first { ["总计", "合计", "全部课程", "毕业要求", "培养方案总计"].contains($0.name.trimmingCharacters(in: .whitespaces)) }
        let requiredTotal = (planTotalCredits ?? 0) > 0 ? planTotalCredits! : ((summary?.requiredCredits ?? 0) > 0 ? summary!.requiredCredits : requiredTotalRaw)
        let percent = requiredTotal > 0 ? min(100, Int(((earnedTotal / requiredTotal) * 100).rounded())) : 0
        return CreditsProgress(categories: categories, earnedTotal: earnedTotal, requiredTotal: requiredTotal, completionPercent: percent, requiredOnly: requiredOnly)
    }
}

extension String {
    func firstMatch(_ pattern: String) -> String? {
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        let range = NSRange(startIndex..., in: self)
        guard let match = regex.firstMatch(in: self, range: range) else { return nil }
        for i in 1..<match.numberOfRanges {
            if let r = Range(match.range(at: i), in: self) {
                let value = String(self[r])
                if !value.isEmpty { return value }
            }
        }
        if let r = Range(match.range, in: self) { return String(self[r]) }
        return nil
    }
}

extension ScoreItem: Hashable {
    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}

/// Published cohort-specific rule, using raw attempts and confirmed grade state.
enum RecommendAcademicStatus {
    static func policyFor(_ profile: PersonalInfo?) -> RecommendPolicy? {
        guard let profile else { return nil }
        let grade = profile.grade.trimmingCharacters(in: .whitespacesAndNewlines)
        let type = profile.studentType.trimmingCharacters(in: .whitespacesAndNewlines)
        guard profile.college.trimmingCharacters(in: .whitespacesAndNewlines) == "计算机科学与技术学院",
              grade.range(of: #"^\d{4}\s*级?$"#, options: .regularExpression) != nil,
              let year = Int(grade.prefix(4)), year >= 2024,
              type.contains("本科"), !type.contains("非本科"), !type.contains("研究生") else { return nil }
        return RecommendPolicy(id: "hrbust-cs-2024", title: "计算机学院 · 2024级起", date: "2026-10-26", reference: "https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm")
    }
    private static func key(_ item: ScoreItem) -> String {
        let id=item.courseId.trimmingCharacters(in: .whitespacesAndNewlines); return id.isEmpty ? item.courseName : id
    }
    private static func type(_ item: ScoreItem) -> String {
        if item.property.contains("必修") { return "required" }
        if item.property.contains("限选") { return "limited" }
        if item.property.contains("任选") || item.property.contains("公选") { return "elective" }
        return "unknown"
    }
    static func build(_ raw: [ScoreItem], profile: PersonalInfo?) -> RecommendStats {
        let policy=policyFor(profile)
        let released=Dictionary(grouping:raw.filter{!$0.pending},by:key)
        let deduped=GpaCalculator.dedupeScores(raw).map { entry -> DedupedScore in
            if entry.item.pending, let known=released[key(entry.item)],let best=GpaCalculator.dedupeScores(known).first {
                var result=entry;result.item=best.item;return result
            }
            return entry
        }
        let checked=deduped.filter { entry in
            policy != nil ? ["required","limited"].contains(type(entry.item)) : GpaCalculator.isRequired(entry.item.property) && entry.item.credit > 0
        }
        let relevant=policy != nil ? deduped : checked
        let pending=relevant.filter{$0.item.pending}.count
        let unknown=policy != nil ? deduped.filter{type($0.item)=="unknown" || $0.item.courseId.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty}.count + raw.filter{key($0).isEmpty}.count : 0
        let failed=checked.filter{!$0.item.pending && !$0.item.passed}.count
        let confirmed=checked.filter{!$0.item.pending}.count
        var retakes=Set(relevant.filter{$0.isRetake}.map{key($0.item)})
        if policy != nil {retakes.formUnion(raw.filter{type($0)=="elective" && !$0.pending && !$0.passed}.map(key))}
        retakes.remove("")
        let limit=GpaCalculator.recommendRetakeLimit
        let allPassed:Bool?=failed>0 ? false : confirmed==0 || checked.contains(where:{$0.item.pending}) || unknown>0 ? nil : true
        let qualified:Bool?=policy==nil ? nil : allPassed==false || retakes.count>limit ? false : policy != nil && allPassed==true && pending==0 && unknown==0 ? true : nil
        let status=policy==nil ? "rule-unknown" : qualified==false ? "unmet" : qualified==true ? "met" : "pending"
        return RecommendStats(gpa:nil,courseCount:checked.count,allPassed:allPassed,retakeCount:retakes.count,retakeLimit:policy == nil ? nil : limit,qualified:qualified,policy:policy,status:status,confirmedCount:confirmed,failedCount:failed,pendingCount:pending,unknownCount:unknown)
    }
}
