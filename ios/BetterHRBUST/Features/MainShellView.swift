import SwiftUI

struct MainShellView: View {
    @EnvironmentObject var app: AppState

    var body: some View {
        TabView(selection: $app.selectedTab) {
            Tab("概览", systemImage: "house.fill", value: AppTab.dashboard) {
                NavigationStack { DashboardView() }
            }
            Tab("课表", systemImage: "calendar", value: AppTab.timetable) {
                NavigationStack { TimetableView() }
            }
            Tab("学业", systemImage: "graduationcap.fill", value: AppTab.academic) {
                NavigationStack { AcademicHubView() }
            }
            Tab("我的", systemImage: "person.fill", value: AppTab.mine) {
                NavigationStack { MineView() }
            }
        }
        .tabViewBottomAccessory {
            Button {
                app.openSecondary(.aiAssistant)
            } label: {
                Label("AI 教务助手", systemImage: "sparkles")
            }
            .accessibilityIdentifier("ai-entry")
        }
        .sheet(item: Binding(
            get: { app.secondaryStack.last },
            set: { if $0 == nil { app.closeSecondary() } }
        )) { page in
            NavigationStack {
                SecondaryHostView(page: page)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { app.secondaryStack.removeAll() }
                        }
                    }
            }
        }
        .sheet(item: $app.webTarget) { target in
            NavigationStack {
                WebContainerView(url: target.url, title: target.title, restrictCampusHosts: target.url.contains("hrbust.edu.cn"))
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
        case .aiAssistant: AIAssistantView()
        case .teachingProcess: TeachingProcessView()
        case .examHistory: ExamHistoryView()
        case .program: ProgramView()
        case .classrooms: ClassroomsView()
        case .courses: CoursesView()
        case .profile: ProfileView()
        case .evaluation: EvaluationView()
        case .resources: ResourcesView()
        case .portalNews: PortalNewsView()
        case .portalFiles: PortalFilesView()
        case .portalAllNotices: PortalAllArticlesView(title: "全部公告", items: app.portalNews)
        case .portalAllNews: PortalAllArticlesView(title: "全部教学新闻", items: app.portalNews)
        case .courseLibrary: CourseLibraryView()
        case .nativeEntries: NativeEntriesView()
        case .nekoHub: NekoHubView()
        case .feedback: FeedbackView()
        case .licenses: LicensesView()
        case .campusServices: CampusServicesView()
        case .webContainer: WebContainerView(url: app.webTarget?.url ?? AcademicHttpClient.officialBase + "index_new.jsp", title: app.webTarget?.title ?? "教务原站", restrictCampusHosts: false)
        }
    }
}
