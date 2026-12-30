import Foundation
#if canImport(SwiftUI)
import SwiftUI
#endif

enum AppLanguage: String, CaseIterable, Identifiable {
    case system = "system"
    case zhCN = "zh-CN"
    case en = "en"

    var id: String { rawValue }

    /// Full ordered selector label used in language menus and pickers.
    var menuLabel: String {
        switch self {
        case .system: return L10n.isEnglish ? "System Default" : "跟随系统"
        case .zhCN: return "简体中文"
        case .en: return "English"
        }
    }

    /// Single active language label (`跟随系统` / `System Default`, `简体中文`, `English`).
    var pickerOptionLabel: String {
        menuLabel
    }
}

enum ResolvedLanguage: String, Equatable {
    case zhCN = "zh-CN"
    case en = "en"

    var swiftLocale: Locale {
        switch self {
        case .zhCN: return Locale(identifier: "zh-Hans")
        case .en: return Locale(identifier: "en")
        }
    }
}

enum L10n {
    /// Kept in sync with `AppState.effectiveLanguage` so both SwiftUI views and non-view helpers agree.
    static var current: ResolvedLanguage = .zhCN

    static var isEnglish: Bool { current == .en }

    static func resolve(
        preference: AppLanguage,
        preferredLanguages: [String] = Locale.preferredLanguages
    ) -> ResolvedLanguage {
        switch preference {
        case .zhCN:
            return .zhCN
        case .en:
            return .en
        case .system:
            for raw in preferredLanguages {
                let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                    .lowercased()
                    .replacingOccurrences(of: "_", with: "-")
                if normalized.hasPrefix("en") { return .en }
                if normalized.hasPrefix("zh") { return .zhCN }
            }
            return .zhCN
        }
    }

    /// Returns the localized string for the currently active app language.
    static func t(_ zh: String, _ en: String) -> String {
        isEnglish ? en : zh
    }

    /// Formats a teaching week label according to glossary conventions (`Week 5` / `第 5 周`).
    static func weekLabel(_ week: Int) -> String {
        isEnglish ? "Week \(week)" : "第 \(week) 周"
    }

    static func weekRangeLabel(_ start: Int, _ end: Int) -> String {
        isEnglish ? "Week \(start)–\(end)" : "第 \(start)–\(end) 周"
    }

    /// Unambiguous weekday names (`Mon`–`Sun` / `周一`–`周日`).
    static func weekdayShort(_ day: Int) -> String {
        let zh = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]
        let en = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
        let idx = max(0, min(6, day - 1))
        return isEnglish ? en[idx] : zh[idx]
    }

    static func weekdayFull(_ day: Int) -> String {
        let zh = ["星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"]
        let en = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]
        let idx = max(0, min(6, day - 1))
        return isEnglish ? en[idx] : zh[idx]
    }

    /// 100-minute HRBUST teaching block label (`Block 1` / `第1大节`).
    static func blockLabel(_ period: Int) -> String {
        isEnglish ? "Block \(period)" : "第\(period)大节"
    }

    static func periodLabel(_ period: Int) -> String {
        isEnglish ? "Period \(period)" : "第\(period)节"
    }

    static func creditsLabel(_ value: Double) -> String {
        let formatted = formatCleanNumber(value)
        if isEnglish {
            return value == 1 ? "\(formatted) Credit" : "\(formatted) Credits"
        }
        return "\(formatted) 学分"
    }

    /// Unambiguous ISO date format (`YYYY-MM-DD`).
    static func isoDate(_ date: Date) -> String {
        isoDateFormatter.string(from: date)
    }

    /// Short date format (`MM-DD` in English, `M月d日` in Chinese).
    static func shortDate(_ date: Date) -> String {
        isEnglish ? shortEnDateFormatter.string(from: date) : shortZhDateFormatter.string(from: date)
    }

    /// Header date format (`YYYY-MM-DD  Wed` in English, `M月d日  EEEE` in Chinese).
    static func headerDate(_ date: Date) -> String {
        if isEnglish {
            return headerEnDateFormatter.string(from: date)
        }
        return headerZhDateFormatter.string(from: date)
    }

    /// Short date + 24h time (`MM-DD HH:mm`).
    static func dateTimeShort(_ date: Date) -> String {
        dateTimeShortFormatter.string(from: date)
    }

    /// Full ISO date + 24h time (`YYYY-MM-DD HH:mm:ss`).
    static func dateTimeFull(_ date: Date) -> String {
        dateTimeFullFormatter.string(from: date)
    }

    // MARK: - Display-Only Academic Term Mapping (Never Mutate Raw Data or Parser Keywords)

    static func mapCourseProperty(_ raw: String) -> String {
        guard isEnglish else { return raw }
        switch raw.trimmingCharacters(in: .whitespacesAndNewlines) {
        case "必修": return "Required"
        case "限选": return "Restricted Elective"
        case "任选": return "Free Elective"
        case "公选": return "General Elective"
        case "实践": return "Practicum"
        case "实验": return "Lab"
        default: return raw
        }
    }

    static func mapScoreLevel(_ raw: String) -> String {
        guard isEnglish else { return raw }
        switch raw.trimmingCharacters(in: .whitespacesAndNewlines) {
        case "优秀": return "Excellent"
        case "良好": return "Good"
        case "中等": return "Fair"
        case "及格": return "Pass"
        case "不及格": return "Fail"
        case "合格": return "Pass"
        case "不合格": return "Fail"
        default: return raw
        }
    }

    static func mapExamType(_ raw: String) -> String {
        guard isEnglish else { return raw }
        switch raw.trimmingCharacters(in: .whitespacesAndNewlines) {
        case "正常考试": return "Regular Exam"
        case "补考": return "Makeup Exam"
        case "重修": return "Retake"
        default: return raw
        }
    }

    static func mapEvaluationStatus(_ raw: String) -> String {
        guard isEnglish else { return raw }
        switch raw.trimmingCharacters(in: .whitespacesAndNewlines) {
        case "已评估": return "Evaluated"
        case "未评估": return "Pending"
        default: return raw
        }
    }

    // MARK: - AI Assistant Prompt Instruction (Glossary Rule #5)

    static var aiDefaultLanguageInstruction: String {
        if isEnglish {
            return "Default reply language is English. If the user asks in another language, reply in the language the user uses."
        }
        return "默认回复语言为简体中文；若用户使用其他语言提问，请使用用户提问的语言回复。"
    }

    // MARK: - Formatters

    private static let isoDateFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    private static let shortEnDateFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "MM-dd"
        return f
    }()

    private static let shortZhDateFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.dateFormat = "M月d日"
        return f
    }()

    private static let headerEnDateFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd  EEE"
        return f
    }()

    private static let headerZhDateFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.dateFormat = "M月d日  EEEE"
        return f
    }()

    private static let dateTimeShortFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "MM-dd HH:mm"
        return f
    }()

    private static let dateTimeFullFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd HH:mm:ss"
        return f
    }()
}

#if canImport(SwiftUI)
// MARK: - Reusable Full Language Picker Menu

/// Full selectable language menu (`跟随系统` / `System Default`, `简体中文`, `English`).
/// Intentionally NOT a binary toggle so users can always switch back to System Default.
struct LanguagePickerMenu: View {
    @EnvironmentObject var app: AppState
    var compact: Bool = false

    private var selectionBinding: Binding<AppLanguage> {
        Binding(
            get: { app.languagePreference },
            set: { app.setLanguage($0) }
        )
    }

    var body: some View {
        Menu {
            Picker(L10n.t("语言", "Language"), selection: selectionBinding) {
                ForEach(AppLanguage.allCases) { option in
                    Text(option.pickerOptionLabel).tag(option)
                }
            }
        } label: {
            if compact {
                HStack(spacing: 4) {
                    Image(systemName: "globe")
                        .font(.caption.weight(.semibold))
                    Text(app.languagePreference.menuLabel)
                        .font(.caption.weight(.medium))
                        .lineLimit(1)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(Color(.tertiarySystemFill), in: Capsule())
            } else {
                HStack(spacing: 12) {
                    IconTile(systemImage: "globe", tint: .blue, size: 34)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L10n.t("语言", "Language"))
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(.primary)
                        Text(app.languagePreference.pickerOptionLabel)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.tertiary)
                }
                .padding(.vertical, 2)
            }
        }
        .accessibilityLabel(L10n.t("语言", "Language"))
        .accessibilityIdentifier("language-picker")
    }
}
#endif
