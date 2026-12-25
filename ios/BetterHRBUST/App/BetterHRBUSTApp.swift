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
        ZStack(alignment: .top) {
            if app.isLoggedIn {
                MainShellView()
            } else {
                LoginView()
            }
            VStack {
                if app.isDemoMode && app.isLoggedIn { DemoBanner().padding(.top, 52) }
                SessionBanner()
                Spacer()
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
