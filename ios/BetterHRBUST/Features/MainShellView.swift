import SwiftUI
import UIKit

struct MainShellView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private var isRegularWidth: Bool {
        horizontalSizeClass == .regular
    }

    /// Only iPadOS renders an expandable sidebar for `TabView(.sidebarAdaptable)`.
    /// Keeping `padTabView` and `phoneTabView` separated at the stable device idiom boundary avoids
    /// `TabContentBuilder` conditional type-inference issues, never tears down views during Duo fold/unfold
    /// or iPad window resizing, and guarantees iPhone / iPhone Duo strictly retain only the 5 core tabs.
    private var isPadDevice: Bool {
        UIDevice.current.userInterfaceIdiom == .pad
    }

    private var allowsSidebarSections: Bool {
        isPadDevice && isRegularWidth
    }

    var body: some View {
        Group {
            if isPadDevice {
                padTabView
            } else {
                phoneTabView
            }
        }
        .onAppear {
            app.isRegularWidth = isRegularWidth
        }
        .onChange(of: app.shellDestination) { _, newValue in
            app.secondaryTabPath.removeAll()
            switch newValue {
            case .tab(.ai):
                if !isRegularWidth {
                    let target = app.lastNonAITab == .ai ? .dashboard : app.lastNonAITab
                    app.shellDestination = .tab(target)
                    app.showAIAssistant = true
                }
            case .tab(let tab):
                app.lastNonAITab = tab
            case .secondary(let page):
                // If somehow navigated to a sidebar-only page while the sidebar is collapsed,
                // keep the collapsed top/bottom tab bar strictly at 5 core tabs and push inside NavigationStack.
                if !allowsSidebarSections || (app.tabBarPlacement != nil && app.tabBarPlacement != .sidebar) {
                    migrateSecondaryDestinationToTabStack(page)
                }
            }
        }
        .onChange(of: app.tabBarPlacement) { _, newPlacement in
            guard let newPlacement else { return }
            if newPlacement != .sidebar {
                if case .secondary(let page) = app.shellDestination {
                    migrateSecondaryDestinationToTabStack(page)
                }
            } else {
                // When the user expands the iPad sidebar while viewing a pushed sidebar page,
                // promote it into the sidebar destination so selection highlights in sync.
                if case .tab(let tab) = app.shellDestination,
                   let top = app.tabPaths[tab]?.last,
                   top.isSidebarPage {
                    app.tabPaths[tab]?.removeAll()
                    app.shellDestination = .secondary(top)
                }
            }
        }
        .onChange(of: horizontalSizeClass) { _, newSizeClass in
            app.isRegularWidth = (newSizeClass == .regular)
            if newSizeClass == .regular {
                if app.showAIAssistant {
                    app.showAIAssistant = false
                    app.shellDestination = .tab(.ai)
                }
            } else {
                switch app.shellDestination {
                case .tab(.ai):
                    let target = app.lastNonAITab == .ai ? .dashboard : app.lastNonAITab
                    app.shellDestination = .tab(target)
                    app.showAIAssistant = true
                case .secondary(let page):
                    let target = app.lastNonAITab == .ai ? .dashboard : app.lastNonAITab
                    app.shellDestination = .tab(target)
                    if app.secondaryStack.isEmpty {
                        app.secondaryStack = [page]
                    }
                case .tab(let tab):
                    if let pushed = app.tabPaths[tab], !pushed.isEmpty {
                        app.tabPaths[tab] = []
                        if app.secondaryStack.isEmpty {
                            app.secondaryStack = pushed
                        }
                    }
                }
            }
        }
        .onChange(of: app.pendingOpenAI) { _, pending in
            guard pending else { return }
            app.pendingOpenAI = false
            if isRegularWidth {
                app.showAIAssistant = false
                app.shellDestination = .tab(.ai)
            } else {
                app.showAIAssistant = true
            }
        }
        .fullScreenCover(isPresented: Binding(
            get: { !isRegularWidth && app.showAIAssistant },
            set: { if !$0 { app.showAIAssistant = false } }
        )) {
            NavigationStack {
                AIAssistantView(showsCloseButton: true)
            }
        }
        .sheet(isPresented: Binding(
            get: { isRegularWidth && app.showAIAssistant },
            set: { if !$0 { app.showAIAssistant = false } }
        )) {
            NavigationStack {
                AIAssistantView(showsCloseButton: true)
            }
            .adaptiveSheetSizing(.page)
        }
        .sheet(isPresented: Binding(
            get: { !app.secondaryStack.isEmpty },
            set: { if !$0 { app.secondaryStack.removeAll() } }
        )) {
            if let rootPage = app.secondaryStack.first {
                NavigationStack(path: Binding(
                    get: { Array(app.secondaryStack.dropFirst()) },
                    set: { newTail in
                        app.secondaryStack = [rootPage] + newTail
                    }
                )) {
                    SecondaryHostView(page: rootPage)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) {
                                Button("关闭") { app.secondaryStack.removeAll() }
                            }
                        }
                        .navigationDestination(for: SecondaryPage.self) { nextPage in
                            SecondaryHostView(page: nextPage)
                        }
                }
                .adaptiveSheetSizing(.page)
            }
        }
        .sheet(item: $app.webTarget) { target in
            NavigationStack {
                WebContainerView(
                    url: target.url,
                    title: target.title,
                    restrictCampusHosts: target.url.contains("hrbust.edu.cn")
                )
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("关闭") { app.webTarget = nil }
                    }
                }
            }
            .adaptiveSheetSizing(.page)
        }
    }

    private var phoneTabView: some View {
        TabView(selection: $app.shellDestination) {
            aiTab
            dashboardTab
            timetableTab
            academicTab
            mineTab
        }
    }

    private var padTabView: some View {
        TabView(selection: $app.shellDestination) {
            aiTab
            dashboardTab
            timetableTab
            academicTab
            mineTab

            TabSection("教务查询") {
                sidebarTab(for: .program)
                sidebarTab(for: .classrooms)
                sidebarTab(for: .courses)
                sidebarTab(for: .courseLibrary)
                sidebarTab(for: .teachingProcess)
            }
            .tabPlacement(.sidebarOnly)
            .defaultVisibility(.hidden, for: .tabBar)
            .customizationBehavior(.disabled, for: .tabBar)

            TabSection("校园与服务") {
                sidebarTab(for: .portalNews)
                sidebarTab(for: .portalFiles)
                sidebarTab(for: .resources)
                sidebarTab(for: .evaluation)
                sidebarTab(for: .campusServices)
                sidebarTab(for: .nekoHub)
            }
            .tabPlacement(.sidebarOnly)
            .defaultVisibility(.hidden, for: .tabBar)
            .customizationBehavior(.disabled, for: .tabBar)
        }
        .tabViewStyle(.sidebarAdaptable)
    }

    @MainActor
    private var aiTab: some TabContent<ShellDestination> {
        Tab(AppTab.ai.title, systemImage: AppTab.ai.icon, value: ShellDestination.tab(.ai)) {
            NavigationStack(path: app.tabPathBinding(for: .ai)) {
                AIAssistantView(showsCloseButton: false)
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .modifier(TabBarPlacementReporter())
            .accessibilityIdentifier("ai-entry")
        }
    }

    @MainActor
    private var dashboardTab: some TabContent<ShellDestination> {
        Tab(AppTab.dashboard.title, systemImage: AppTab.dashboard.icon, value: ShellDestination.tab(.dashboard)) {
            NavigationStack(path: app.tabPathBinding(for: .dashboard)) {
                DashboardView()
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .modifier(TabBarPlacementReporter())
        }
    }

    @MainActor
    private var timetableTab: some TabContent<ShellDestination> {
        Tab(AppTab.timetable.title, systemImage: AppTab.timetable.icon, value: ShellDestination.tab(.timetable)) {
            NavigationStack(path: app.tabPathBinding(for: .timetable)) {
                TimetableView()
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .modifier(TabBarPlacementReporter())
        }
    }

    @MainActor
    private var academicTab: some TabContent<ShellDestination> {
        Tab(AppTab.academic.title, systemImage: AppTab.academic.icon, value: ShellDestination.tab(.academic)) {
            NavigationStack(path: app.tabPathBinding(for: .academic)) {
                AcademicHubView()
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .modifier(TabBarPlacementReporter())
        }
    }

    @MainActor
    private var mineTab: some TabContent<ShellDestination> {
        Tab(AppTab.mine.title, systemImage: AppTab.mine.icon, value: ShellDestination.tab(.mine)) {
            NavigationStack(path: app.tabPathBinding(for: .mine)) {
                MineView()
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .modifier(TabBarPlacementReporter())
        }
    }

    private func migrateSecondaryDestinationToTabStack(_ page: SecondaryPage) {
        let target = app.lastNonAITab == .ai ? .dashboard : app.lastNonAITab
        var path = app.tabPaths[target] ?? []
        if path.last != page {
            path.append(page)
            app.tabPaths[target] = path
        }
        app.shellDestination = .tab(target)
    }

    @MainActor
    private func sidebarTab(for page: SecondaryPage) -> some TabContent<ShellDestination> {
        Tab(page.sidebarTitle, systemImage: page.sidebarIcon, value: ShellDestination.secondary(page)) {
            SecondaryTabContainer(page: page)
        }
        .tabPlacement(.sidebarOnly)
        .defaultVisibility(.hidden, for: .tabBar)
        .customizationBehavior(.disabled, for: .tabBar)
    }
}

private struct SecondaryTabContainer: View {
    @EnvironmentObject var app: AppState
    let page: SecondaryPage

    var body: some View {
        NavigationStack(path: $app.secondaryTabPath) {
            VStack(spacing: 0) {
                AppStatusBannerBar()
                SecondaryHostView(page: page)
            }
            .background(Color(.systemGroupedBackground))
            .navigationDestination(for: SecondaryPage.self) { nextPage in
                SecondaryHostView(page: nextPage)
            }
        }
        .modifier(TabBarPlacementReporter())
    }
}

struct SecondaryHostView: View {
    @EnvironmentObject var app: AppState
    let page: SecondaryPage

    var body: some View {
        switch page {
        case .aiAssistant:
            AIAssistantView(showsCloseButton: false)
        case .teachingProcess:
            TeachingProcessView()
        case .examHistory:
            ExamHistoryView()
        case .program:
            ProgramView()
        case .classrooms:
            ClassroomsView()
        case .courses:
            CoursesView()
        case .profile:
            ProfileView()
        case .evaluation:
            EvaluationView()
        case .resources:
            ResourcesView()
        case .portalNews:
            PortalNewsView()
        case .portalFiles:
            PortalFilesView()
        case .portalAllNotices:
            PortalAllArticlesView(title: "全部公告", columnId: PortalCatalog.notices.id, items: app.portalNotices)
        case .portalAllNews:
            PortalAllArticlesView(title: "全部教学新闻", columnId: PortalCatalog.news.id, items: app.portalNews)
        case .courseLibrary:
            CourseLibraryView()
        case .nativeEntries:
            NativeEntriesView()
        case .nekoHub:
            NekoHubView()
        case .feedback:
            FeedbackView()
        case .licenses:
            LicensesView()
        case .campusServices:
            CampusServicesView()
        case .webContainer:
            WebContainerView(
                url: app.webTarget?.url ?? AcademicHttpClient.officialBase + "index_new.jsp",
                title: app.webTarget?.title ?? "教务原站",
                restrictCampusHosts: false
            )
        }
    }
}
