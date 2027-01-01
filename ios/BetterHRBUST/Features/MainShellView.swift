import SwiftUI
import UIKit

struct MainShellView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private var isRegularWidth: Bool {
        horizontalSizeClass == .regular
    }

    private var isPadDevice: Bool {
        UIDevice.current.userInterfaceIdiom == .pad
    }

    /// On phones the assistant is a separate action, not a selected page.
    /// Tapping an already-selected primary tab pops any secondary page back to that tab's root view.
    private var tabSelectionBinding: Binding<AppTab> {
        Binding(
            get: { app.selectedTab },
            set: { newTab in
                if newTab == .ai && !(isPadDevice && isRegularWidth) {
                    app.showAIAssistant = true
                    return
                }
                if newTab == app.selectedTab {
                    app.tabPaths[newTab] = []
                } else {
                    app.selectedTab = newTab
                    if newTab != .ai {
                        app.lastNonAITab = newTab
                    }
                    app.tabPaths[newTab] = []
                }
            }
        )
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
        .onChange(of: horizontalSizeClass) { _, newSizeClass in
            app.isRegularWidth = (newSizeClass == .regular)
            if newSizeClass == .regular {
                guard isPadDevice else { return }
                if app.showAIAssistant {
                    app.showAIAssistant = false
                    app.selectedTab = .ai
                }
            } else {
                if app.selectedTab == .ai {
                    let target = app.lastNonAITab == .ai ? .dashboard : app.lastNonAITab
                    app.selectedTab = target
                    app.showAIAssistant = true
                } else if let pushed = app.tabPaths[app.selectedTab], !pushed.isEmpty {
                    app.tabPaths[app.selectedTab] = []
                    if app.secondaryStack.isEmpty {
                        app.secondaryStack = pushed
                    }
                }
            }
        }
        .onChange(of: app.pendingOpenAI) { _, pending in
            guard pending else { return }
            app.pendingOpenAI = false
            if isPadDevice && isRegularWidth {
                app.showAIAssistant = false
                app.selectedTab = .ai
                app.tabPaths[.ai] = []
            } else {
                app.showAIAssistant = true
            }
        }
        .fullScreenCover(isPresented: Binding(
            get: { !(isPadDevice && isRegularWidth) && app.showAIAssistant },
            set: { if !$0 { app.showAIAssistant = false } }
        )) {
            NavigationStack {
                AIAssistantView(showsCloseButton: true)
            }
        }
        .sheet(isPresented: Binding(
            get: { isPadDevice && isRegularWidth && app.showAIAssistant },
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
                                Button(L10n.t("关闭", "Close")) { app.secondaryStack.removeAll() }
                            }
                        }
                        .navigationDestination(for: SecondaryPage.self) { nextPage in
                            SecondaryHostView(page: nextPage)
                        }
                }
                .adaptiveSheetSizing(.page)
                .sheet(item: webBinding(inSecondary: true)) { webSheet($0) }
            }
        }
        .sheet(item: webBinding(inSecondary: false)) { webSheet($0) }
        .overlay(alignment: .top) {
            SessionBanner().frame(maxWidth: 680).padding(.top, 6)
        }
    }

    private func webBinding(inSecondary: Bool) -> Binding<WebContainerTarget?> {
        Binding(get: {
            (!app.secondaryStack.isEmpty) == inSecondary ? app.webTarget : nil
        }, set: { app.webTarget = $0 })
    }

    private func webSheet(_ target: WebContainerTarget) -> some View {
        NavigationStack {
            WebContainerView(
                url: target.url,
                title: target.title,
                restrictCampusHosts: target.url.contains("hrbust.edu.cn")
            )
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.t("关闭", "Close")) { app.webTarget = nil }
                }
            }
        }
        .adaptiveSheetSizing(.page)
    }

    private var phoneTabView: some View {
        TabView(selection: tabSelectionBinding) {
            dashboardTab
            timetableTab
            academicTab
            mineTab
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            phoneNavigation
        }
    }

    private var phoneNavigation: some View {
        HStack(spacing: 10) {
            HStack(spacing: 0) {
                ForEach([AppTab.dashboard, .timetable, .academic, .mine]) { tab in
                    let selected = app.selectedTab == tab
                    Button {
                        tabSelectionBinding.wrappedValue = tab
                    } label: {
                        VStack(spacing: 3) {
                            Image(systemName: tab.icon)
                                .font(.system(size: 19, weight: .medium))
                                .frame(height: 22)
                            Text(tab.title)
                                .font(.caption2.weight(selected ? .semibold : .regular))
                                .lineLimit(1)
                                .minimumScaleFactor(0.72)
                        }
                        .foregroundStyle(selected ? Color.primary : Color.secondary)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(selected ? Color.primary.opacity(0.12) : .clear, in: Capsule())
                        .contentShape(Capsule())
                    }
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            .padding(4)
            .glassEffect(.regular, in: Capsule())

            Button { app.requestAIAssistant() } label: {
                Image("Assistant")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 46, height: 46)
                    .frame(width: 56, height: 56)
                    .contentShape(Circle())
            }
            .glassEffect(.regular.interactive(), in: Circle())
            .accessibilityLabel(L10n.t("AI 教务助手", "AI Assistant"))
            .accessibilityIdentifier("ai-entry")
        }
        .buttonStyle(.plain)
        .frame(maxWidth: 530)
        .padding(.horizontal, 14)
        .padding(.vertical, 4)
    }

    /// Registers strictly the 5 primary tabs so iPadOS's collapsed floating top tab bar
    /// can never promote a 6th tab button when the sidebar collapses.
    /// Secondary destinations live exclusively inside `.tabViewSidebarFooter`, which only renders
    /// when the iPad sidebar is expanded.
    private var padTabView: some View {
        TabView(selection: tabSelectionBinding) {
            aiTab
            dashboardTab
            timetableTab
            academicTab
            mineTab
        }
        .tabViewStyle(.sidebarAdaptable)
        .tabViewSidebarFooter {
            sidebarSecondarySections
        }
    }

    private var sidebarSecondarySections: some View {
        VStack(alignment: .leading, spacing: 14) {
            Divider()
                .padding(.vertical, 2)

            sidebarSection(title: L10n.t("教务查询", "Academic Queries"), pages: SecondaryPage.sidebarAcademicPages)
            sidebarSection(title: L10n.t("校园与服务", "Campus & Services"), pages: SecondaryPage.sidebarCampusPages)
        }
        .padding(.top, 4)
        .padding(.bottom, 12)
    }

    private func sidebarSection(title: String, pages: [SecondaryPage]) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .padding(.horizontal, 10)
                .padding(.bottom, 4)

            ForEach(pages) { page in
                let isSelected = app.activeSidebarSecondaryPage == page
                Button {
                    app.openSidebarSecondary(page)
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: page.sidebarIcon)
                            .font(.subheadline.weight(.medium))
                            .frame(width: 22, alignment: .center)
                            .foregroundStyle(isSelected ? AppTheme.brand : .secondary)
                        Text(page.sidebarTitle)
                            .font(.subheadline.weight(isSelected ? .semibold : .regular))
                            .foregroundStyle(isSelected ? AppTheme.brand : .primary)
                            .lineLimit(1)
                        Spacer(minLength: 4)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        isSelected ? AppTheme.brand.opacity(0.14) : Color.clear,
                        in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                    )
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(page.sidebarTitle)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
    }

    @MainActor
    private var aiTab: some TabContent<AppTab> {
        Tab(AppTab.ai.title, systemImage: AppTab.ai.icon, value: AppTab.ai) {
            NavigationStack(path: app.tabPathBinding(for: .ai)) {
                AIAssistantView(showsCloseButton: false)
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .toolbar(isPadDevice ? .automatic : .hidden, for: .tabBar)
            .modifier(TabBarPlacementReporter())
            .accessibilityIdentifier("ai-entry")
        }
    }

    @MainActor
    private var dashboardTab: some TabContent<AppTab> {
        Tab(AppTab.dashboard.title, systemImage: AppTab.dashboard.icon, value: AppTab.dashboard) {
            NavigationStack(path: app.tabPathBinding(for: .dashboard)) {
                DashboardView()
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .toolbar(isPadDevice ? .automatic : .hidden, for: .tabBar)
            .modifier(TabBarPlacementReporter())
        }
    }

    @MainActor
    private var timetableTab: some TabContent<AppTab> {
        Tab(AppTab.timetable.title, systemImage: AppTab.timetable.icon, value: AppTab.timetable) {
            NavigationStack(path: app.tabPathBinding(for: .timetable)) {
                TimetableView()
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .toolbar(isPadDevice ? .automatic : .hidden, for: .tabBar)
            .modifier(TabBarPlacementReporter())
        }
    }

    @MainActor
    private var academicTab: some TabContent<AppTab> {
        Tab(AppTab.academic.title, systemImage: AppTab.academic.icon, value: AppTab.academic) {
            NavigationStack(path: app.tabPathBinding(for: .academic)) {
                AcademicHubView()
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .toolbar(isPadDevice ? .automatic : .hidden, for: .tabBar)
            .modifier(TabBarPlacementReporter())
        }
    }

    @MainActor
    private var mineTab: some TabContent<AppTab> {
        Tab(AppTab.mine.title, systemImage: AppTab.mine.icon, value: AppTab.mine) {
            NavigationStack(path: app.tabPathBinding(for: .mine)) {
                MineView()
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .toolbar(isPadDevice ? .automatic : .hidden, for: .tabBar)
            .modifier(TabBarPlacementReporter())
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
        case .elective:
            ElectiveView()
        case .resources:
            ResourcesView()
        case .portalNews:
            PortalNewsView()
        case .portalFiles:
            PortalFilesView()
        case .portalAllNotices:
            PortalAllArticlesView(title: L10n.t("全部公告", "All Notices"), columnId: PortalCatalog.notices.id, items: app.portalNotices)
        case .portalAllNews:
            PortalAllArticlesView(title: L10n.t("全部教学新闻", "All Academic News"), columnId: PortalCatalog.news.id, items: app.portalNews)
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
        case .language:
            LanguageSettingsView()
        case .webContainer:
            WebContainerView(
                url: app.webTarget?.url ?? AcademicHttpClient.officialBase + "index_new.jsp",
                title: app.webTarget?.title ?? L10n.t("教务原站", "Academic Portal"),
                restrictCampusHosts: false
            )
        }
    }
}
