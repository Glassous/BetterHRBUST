import SwiftUI

struct MainShellView: View {
    @EnvironmentObject var app: AppState

    var body: some View {
        TabView(selection: $app.selectedTab) {
            Tab(AppTab.ai.title, systemImage: AppTab.ai.icon, value: AppTab.ai) {
                Color.clear
                    .accessibilityIdentifier("ai-entry")
            }
            Tab(AppTab.dashboard.title, systemImage: AppTab.dashboard.icon, value: AppTab.dashboard) {
                NavigationStack { DashboardView() }
            }
            Tab(AppTab.timetable.title, systemImage: AppTab.timetable.icon, value: AppTab.timetable) {
                NavigationStack { TimetableView() }
            }
            Tab(AppTab.academic.title, systemImage: AppTab.academic.icon, value: AppTab.academic) {
                NavigationStack { AcademicHubView() }
            }
            Tab(AppTab.mine.title, systemImage: AppTab.mine.icon, value: AppTab.mine) {
                NavigationStack { MineView() }
            }
        }
        .onChange(of: app.selectedTab) { _, newValue in
            if newValue == .ai {
                let target = app.lastNonAITab == .ai ? .dashboard : app.lastNonAITab
                app.selectedTab = target
                app.showAIAssistant = true
            } else {
                app.lastNonAITab = newValue
            }
        }
        .fullScreenCover(isPresented: $app.showAIAssistant) {
            NavigationStack {
                AIAssistantView(showsCloseButton: true)
            }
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
