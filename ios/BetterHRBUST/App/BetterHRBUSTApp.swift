import SwiftUI

@main
struct BetterHRBUSTApp: App {
    @StateObject private var app = AppState()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
                .environmentObject(app.atrust)
                .preferredColorScheme(colorScheme)
                .tint(app.monetEnabled ? app.coverSeed : AppTheme.brand)
        }
        .commands {
            CommandMenu("导航") {
                Button("概览") {
                    app.selectTab(.dashboard)
                }
                .keyboardShortcut("1", modifiers: .command)

                Button("课表") {
                    app.selectTab(.timetable)
                }
                .keyboardShortcut("2", modifiers: .command)

                Button("学业") {
                    app.selectTab(.academic)
                }
                .keyboardShortcut("3", modifiers: .command)

                Button("我的") {
                    app.selectTab(.mine)
                }
                .keyboardShortcut("4", modifiers: .command)

                Divider()

                Button("AI 教务助手") {
                    app.requestAIAssistant()
                }
                .keyboardShortcut("a", modifiers: [.command, .shift])

                Divider()

                Button("同步教务数据") {
                    guard app.isLoggedIn else { return }
                    Task { @MainActor in
                        await app.syncAll(manual: true)
                        await app.loadPortal()
                    }
                }
                .keyboardShortcut("r", modifiers: .command)
            }
        }
    }

    private var colorScheme: ColorScheme? {
        switch app.appearance {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

struct RootView: View {
    @EnvironmentObject var app: AppState

    var body: some View {
        ZStack {
            Group {
                if app.isLoggedIn {
                    MainShellView()
                } else {
                    LoginView()
                }
            }
            .safeAreaInset(edge: .top, spacing: 0) {
                VStack(spacing: 8) {
                    if app.isDemoMode && app.isLoggedIn {
                        DemoBanner()
                    }
                    SessionBanner()
                        .frame(maxWidth: 680)
                }
                .frame(maxWidth: .infinity)
                .padding(.top, app.isDemoMode && app.isLoggedIn || app.showSessionBanner ? 6 : 0)
            }
            if app.showGuide && app.isLoggedIn {
                GuideOverlay()
            }
        }
        .task {
            if app.isLoggedIn && !app.isDemoMode {
                await app.syncAll(manual: false)
            }
            await app.loadPortal()
        }
    }
}
