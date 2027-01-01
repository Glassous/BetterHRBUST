import SwiftUI

enum AppMetrics {
    static let heroRadius: CGFloat = 28
    static let cardRadius: CGFloat = 22
    static let innerRadius: CGFloat = 14
    static let tagRadius: CGFloat = 10
    static let sectionSpacing: CGFloat = 14
    static let gridSpacing: CGFloat = 12
    static let horizontalPadding: CGFloat = 16
}

enum AppTheme {
    // A foreground label becomes white in dark mode. Filled controls need their own tint.
    static let controlTint = Color(red: 0.385, green: 0.455, blue: 0.505)
    static let switchTint = Color(red: 0.12, green: 0.51, blue: 0.43)

    static let brand = Color(red: 0.388, green: 0.400, blue: 0.945)
    static let rose = Color(red: 0.96, green: 0.35, blue: 0.45)
    static let amber = Color(red: 0.96, green: 0.62, blue: 0.18)
    static let emerald = Color(red: 0.18, green: 0.72, blue: 0.52)

    static let coursePalette: [Color] = [
        Color(red: 0.39, green: 0.45, blue: 0.95),
        Color(red: 0.18, green: 0.65, blue: 0.58),
        Color(red: 0.93, green: 0.52, blue: 0.24),
        Color(red: 0.85, green: 0.35, blue: 0.52),
        Color(red: 0.42, green: 0.60, blue: 0.25),
        Color(red: 0.28, green: 0.53, blue: 0.85),
        Color(red: 0.62, green: 0.38, blue: 0.85),
        Color(red: 0.16, green: 0.62, blue: 0.78)
    ]

    static func courseColor(_ name: String) -> Color {
        var hash = 0
        for scalar in name.unicodeScalars {
            hash = (hash &* 31) &+ Int(scalar.value)
        }
        return coursePalette[abs(hash) % coursePalette.count]
    }
}

struct GlassCard<Content: View>: View {
    @EnvironmentObject var app: AppState
    var padding: CGFloat = 14
    var cornerRadius: CGFloat = AppMetrics.cardRadius
    var content: () -> Content

    init(padding: CGFloat = 14, cornerRadius: CGFloat = AppMetrics.cardRadius, @ViewBuilder content: @escaping () -> Content) {
        self.padding = padding
        self.cornerRadius = cornerRadius
        self.content = content
    }

    var body: some View {
        content()
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .fill(Color(.secondarySystemGroupedBackground))
            }
    }
}

struct TintedCard<Content: View>: View {
    var tint: Color
    var padding: CGFloat = 16
    var cornerRadius: CGFloat = AppMetrics.cardRadius
    var content: () -> Content

    init(tint: Color, padding: CGFloat = 16, cornerRadius: CGFloat = AppMetrics.cardRadius, @ViewBuilder content: @escaping () -> Content) {
        self.tint = tint
        self.padding = padding
        self.cornerRadius = cornerRadius
        self.content = content
    }

    var body: some View {
        content()
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(tint.opacity(0.14), in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
    }
}

struct StatusPill: View {
    var text: String
    var color: Color = AppTheme.brand
    var systemImage: String? = nil

    var body: some View {
        HStack(spacing: 3) {
            if let systemImage {
                Image(systemName: systemImage)
                    .font(.caption2.weight(.semibold))
            }
            Text(text)
                .font(.caption2.weight(.semibold))
                .lineLimit(1)
        }
        .foregroundStyle(color)
        .padding(.horizontal, 8)
        .padding(.vertical, 3)
        .background(color.opacity(0.14), in: Capsule())
    }
}

struct IconTile: View {
    var systemImage: String
    var tint: Color = AppTheme.brand
    var size: CGFloat = 40

    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: size * 0.46, weight: .semibold))
            .foregroundStyle(tint)
            .frame(width: size, height: size)
            .background(tint.opacity(0.14), in: RoundedRectangle(cornerRadius: size * 0.30, style: .continuous))
    }
}

#if DEBUG
struct DemoBanner: View {
    @EnvironmentObject var app: AppState

    var body: some View {
        let _ = app.effectiveLanguage
        Label(L10n.t("当前为演示数据，不连接真实教务", "Demo data active — not connected to the live Academic Portal"), systemImage: "info.circle.fill")
            .font(.caption.weight(.semibold))
            .foregroundStyle(.white)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(AppTheme.amber, in: Capsule())
            .allowsHitTesting(false)
            .accessibilityIdentifier("demo-banner")
    }
}
#endif

struct AppStatusBannerBar: View {
    @EnvironmentObject var app: AppState
    var compactPadding: Bool = false

    private var hasAnyBanner: Bool {
        app.showsDemoBanner
    }

    var body: some View {
        if hasAnyBanner {
            VStack(spacing: 6) {
                #if DEBUG
                if app.showsDemoBanner {
                    DemoBanner()
                }
                #endif
            }
            .frame(maxWidth: .infinity)
            .padding(.top, compactPadding ? 0 : 8)
            .padding(.bottom, compactPadding ? 0 : 4)
        }
    }
}

struct SessionBanner: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        if app.showSessionBanner && !app.showGuide {
            let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
            HStack(spacing: 10) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(AppTheme.amber)
                VStack(alignment: .leading, spacing: 2) {
                    Text(L10n.t("登录状态已失效", "Session Expired"))
                        .font(.subheadline.weight(.semibold))
                    Text(L10n.t("重新登录后恢复在线同步，离线缓存仍可查看", "Sign in again to resume syncing. Offline Cache remains available."))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                Spacer(minLength: 4)
                Button(L10n.t("重新登录", "Sign In Again")) {
                    app.isLoggedIn = false
                    app.sessionExpired = true
                    app.dismissSessionBanner()
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
                Button {
                    app.dismissSessionBanner()
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(.secondary)
                        .frame(width: 28, height: 28)
                        .background(Color.secondary.opacity(0.14), in: Circle())
                        .frame(width: 40, height: 40)
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(L10n.t("关闭", "Dismiss"))
            }
            .padding(.leading, 12)
            .padding(.trailing, 4)
            .padding(.vertical, 8)
            .background(.ultraThinMaterial, in: shape)
            .overlay(
                shape.strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.75)
            )
            // 拦截横幅自身区域的触摸，避免点击边缘或空白处穿透到下层概览页右上角「更多」按钮
            .contentShape(shape)
            .onTapGesture {}
            .padding(.horizontal)
            .transition(.move(edge: .top).combined(with: .opacity))
        }
    }
}

extension String {
    var trimmedNonEmpty: String? {
        let s = trimmingCharacters(in: .whitespacesAndNewlines)
        return s.isEmpty ? nil : s
    }
}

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
