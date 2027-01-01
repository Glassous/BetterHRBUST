import Combine
import SwiftUI

@main
struct BetterHRBUSTApp: App {
    @StateObject private var app = AppState()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
                .environmentObject(app.atrust)
                .environment(\.locale, app.effectiveSwiftLocale)
                .preferredColorScheme(colorScheme)
                .tint(AppTheme.controlTint)
        }
        .commands {
            CommandMenu(L10n.t("导航", "Navigate")) {
                Button(L10n.t("概览", "Overview")) {
                    app.selectTab(.dashboard)
                }
                .keyboardShortcut("1", modifiers: .command)

                Button(L10n.t("课表", "Schedule")) {
                    app.selectTab(.timetable)
                }
                .keyboardShortcut("2", modifiers: .command)

                Button(L10n.t("学业", "Academics")) {
                    app.selectTab(.academic)
                }
                .keyboardShortcut("3", modifiers: .command)

                Button(L10n.t("我的", "Profile")) {
                    app.selectTab(.mine)
                }
                .keyboardShortcut("4", modifiers: .command)

                Divider()

                Button(L10n.t("AI 教务助手", "AI Assistant")) {
                    app.requestAIAssistant()
                }
                .keyboardShortcut("a", modifiers: [.command, .shift])

                Divider()

                Button(L10n.t("同步教务数据", "Sync Academic Data")) {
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
                    MainShellView(navigation: app.navigation)
                } else {
                    LoginView()
                }
            }
            if app.showGuide && app.isLoggedIn {
                GuideOverlay()
            }
        }
        .onReceive(Timer.publish(every: 60, on: .main, in: .common).autoconnect()) { now in
            if app.isLoggedIn { app.refreshExamTimes(now: now) }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification)) { _ in
            if app.isLoggedIn { app.refreshWeek() }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
            if app.isLoggedIn { app.refreshWeek() }
        }
        .task {
            if app.isLoggedIn && !app.isDemoMode {
                app.checkWeeklyReLoginPrompt()
            }
            await app.verifyATrustOnStartup()
            if app.isLoggedIn && !app.isDemoMode {
                await app.syncAll(manual: false)
            }
            await app.loadPortal()
        }
    }
}
