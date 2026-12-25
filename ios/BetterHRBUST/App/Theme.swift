import SwiftUI

enum AppTheme {
    static let brand = Color(red: 0.388, green: 0.400, blue: 0.945)
    static let rose = Color(red: 0.96, green: 0.35, blue: 0.45)
    static let amber = Color(red: 0.96, green: 0.62, blue: 0.18)
    static let emerald = Color(red: 0.18, green: 0.72, blue: 0.52)

    static func courseColor(_ name: String) -> Color {
        let palette: [Color] = [
            Color(red: 0.39, green: 0.45, blue: 0.95),
            Color(red: 0.20, green: 0.68, blue: 0.62),
            Color(red: 0.95, green: 0.55, blue: 0.28),
            Color(red: 0.85, green: 0.38, blue: 0.55),
            Color(red: 0.45, green: 0.62, blue: 0.28),
            Color(red: 0.35, green: 0.55, blue: 0.85)
        ]
        let hash = abs(name.hashValue)
        return palette[hash % palette.count]
    }
}

struct GlassCard<Content: View>: View {
    @EnvironmentObject var app: AppState
    var content: () -> Content

    init(@ViewBuilder content: @escaping () -> Content) {
        self.content = content
    }

    var body: some View {
        content()
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                if app.powerSaving {
                    RoundedRectangle(cornerRadius: 22, style: .continuous)
                        .fill(Color(.secondarySystemBackground))
                } else {
                    RoundedRectangle(cornerRadius: 22, style: .continuous)
                        .fill(.clear)
                        .glassEffect(.regular, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                }
            }
    }
}

struct DemoBanner: View {
    var body: some View {
        Text("当前为演示数据，截图与操作均不连接真实教务")
            .font(.caption.weight(.semibold))
            .foregroundStyle(.white)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(AppTheme.amber, in: Capsule())
            .accessibilityIdentifier("demo-banner")
    }
}

struct SessionBanner: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        if app.showSessionBanner {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("登录状态已失效").font(.subheadline.weight(.semibold))
                    Text("教务会话已超时，重新登录后将恢复在线同步").font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Button("重新登录") { app.isLoggedIn = false }
                Button("忽略") { app.showSessionBanner = false }
            }
            .padding(12)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal)
        }
    }
}
