import Foundation

enum TimetableLegacyKind: String, Codable, CaseIterable {
    case custom, reschedule, cancelled
    var title: String {
        switch self {
        case .custom: return "自建 / 实验课"
        case .reschedule: return "临时调课"
        case .cancelled: return "停课"
        }
    }
}

struct TimetableLegacyItem: Equatable, Identifiable {
    var kind: TimetableLegacyKind
    var recordId: String
    var name: String
    var detail: String
    var id: String { "\(kind.rawValue):\(recordId)" }
}

/// Archive all terms together but only project the currently verified term. Unscoped records never enter
/// an active timetable until their owner manually confirms them, one record at a time.
struct TimetableOverrideArchive: Codable, Equatable {
    var terms: [String: TimetableOverridesPayload] = [:]
    var legacyOwner: String? = nil
    var legacy = TimetableOverridesPayload()

    func current(_ scope: TimetableAcademicScope?) -> TimetableOverridesPayload {
        guard let scope else { return TimetableOverridesPayload() }
        return terms[scope.archiveKey] ?? TimetableOverridesPayload()
    }

    func pending(_ scope: TimetableAcademicScope?) -> [TimetableLegacyItem] {
        guard let scope, legacyOwner == scope.ownerKey else { return [] }
        return legacy.customCourses.map {
            TimetableLegacyItem(kind: .custom, recordId: $0.id, name: $0.courseName,
                                detail: "\($0.weeks) · \($0.location.isEmpty ? "地点待定" : $0.location)")
        } + legacy.reschedules.map {
            TimetableLegacyItem(kind: .reschedule, recordId: $0.id, name: $0.courseName,
                                detail: "第\($0.week)周 → 第\($0.effectiveTargetWeek)周 · 星期\($0.toDay) 第\($0.toSection)大节")
        } + legacy.cancelledCourses.map {
            TimetableLegacyItem(kind: .cancelled, recordId: $0.id, name: $0.courseName, detail: "第\($0.week)周")
        }
    }

    mutating func update(expected: TimetableAcademicScope?, active: TimetableAcademicScope?,
                         _ mutate: (inout TimetableOverridesPayload) -> Void) -> Bool {
        guard let expected, expected == active else { return false }
        var value = current(expected)
        mutate(&value)
        terms[expected.archiveKey] = value
        return true
    }

    mutating func adopt(_ item: TimetableLegacyItem, expected: TimetableAcademicScope?,
                        active: TimetableAcademicScope?) -> Bool {
        guard let expected, expected == active, legacyOwner == expected.ownerKey else { return false }
        var value = current(expected)
        switch item.kind {
        case .custom:
            guard let i = legacy.customCourses.firstIndex(where: { $0.id == item.recordId }),
                  !value.customCourses.contains(where: { $0.id == item.recordId }) else { return false }
            value.customCourses.append(legacy.customCourses.remove(at: i))
        case .reschedule:
            guard let i = legacy.reschedules.firstIndex(where: { $0.id == item.recordId }),
                  !value.reschedules.contains(where: { $0.id == item.recordId }) else { return false }
            value.reschedules.append(legacy.reschedules.remove(at: i))
        case .cancelled:
            guard let i = legacy.cancelledCourses.firstIndex(where: { $0.id == item.recordId }),
                  !value.cancelledCourses.contains(where: { $0.id == item.recordId }) else { return false }
            value.cancelledCourses.append(legacy.cancelledCourses.remove(at: i))
        }
        terms[expected.archiveKey] = value
        return true
    }
}
