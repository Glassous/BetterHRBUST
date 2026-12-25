import SwiftUI

struct MainShellView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private var isRegularWidth: Bool {
        horizontalSizeClass == .regular
    }

    var body: some View {
        TabView(selection: $app.shellDestination) {
            Tab(AppTab.ai.title, systemImage: AppTab.ai.icon, value: ShellDestination.tab(.ai)) {
                NavigationStack {
                    AIAssistantView(showsCloseButton: false)
                }
                .accessibilityIdentifier("ai-entry")
            }
            Tab(AppTab.dashboard.title, systemImage: AppTab.dashboard.icon, value: ShellDestination.tab(.dashboard)) {
                NavigationStack { DashboardView() }
            }
            Tab(AppTab.timetable.title, systemImage: AppTab.timetable.icon, value: ShellDestination.tab(.timetable)) {
                NavigationStack { TimetableView() }
            }
            Tab(AppTab.academic.title, systemImage: AppTab.academic.icon, value: ShellDestination.tab(.academic)) {
                NavigationStack { AcademicHubView() }
            }
            Tab(AppTab.mine.title, systemImage: AppTab.mine.icon, value: ShellDestination.tab(.mine)) {
                NavigationStack { MineView() }
            }

            TabSection("教务查询") {
                sidebarTab(for: .program)
                sidebarTab(for: .classrooms)
                sidebarTab(for: .courses)
                sidebarTab(for: .courseLibrary)
                sidebarTab(for: .teachingProcess)
            }
            .tabPlacement(.sidebarOnly)

            TabSection("校园与服务") {
                sidebarTab(for: .portalNews)
                sidebarTab(for: .portalFiles)
                sidebarTab(for: .resources)
                sidebarTab(for: .evaluation)
                sidebarTab(for: .campusServices)
                sidebarTab(for: .nekoHub)
            }
            .tabPlacement(.sidebarOnly)
        }
        .tabViewStyle(.sidebarAdaptable)
        .onChange(of: app.shellDestination) { _, newValue in
            switch newValue {
            case .tab(.ai):
                if !isRegularWidth {
                    let target = app.lastNonAITab == .ai ? .dashboard : app.lastNonAITab
                    app.shellDestination = .tab(target)
                    app.showAIAssistant = true
                }
            case .tab(let tab):
                app.lastNonAITab = tab
            case .secondary:
                break
            }
        }
        .onChange(of: horizontalSizeClass) { _, newSizeClass in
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
                case .tab:
                    break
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

    @MainActor
    private func sidebarTab(for page: SecondaryPage) -> some TabContent<ShellDestination> {
        Tab(page.sidebarTitle, systemImage: page.sidebarIcon, value: ShellDestination.secondary(page)) {
            SecondaryTabContainer(page: page)
        }
    }
}

private struct SecondaryTabContainer: View {
    let page: SecondaryPage

    var body: some View {
        NavigationStack {
            SecondaryHostView(page: page)
        }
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
