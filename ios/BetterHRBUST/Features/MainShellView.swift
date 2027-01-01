import SwiftUI
import UIKit

struct MainShellView: View {
    @ObservedObject var navigation: ShellNavigation
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private var isRegularWidth: Bool {
        horizontalSizeClass == .regular
    }

    private var isPadDevice: Bool {
        UIDevice.current.userInterfaceIdiom == .pad
    }

    /// Selection binding that always keeps only the 5 core tabs in `TabView`.
    /// Tapping an already-selected primary tab pops any secondary page back to that tab's root view.
    private var tabSelectionBinding: Binding<AppTab> {
        Binding(
            get: { navigation.selectedTab },
            set: { newTab in
                if newTab == .ai && !isRegularWidth {
                    navigation.showAIAssistant = true
                    return
                }
                if newTab != navigation.selectedTab {
                    navigation.selectedTab = newTab
                    if newTab != .ai {
                        navigation.lastNonAITab = newTab
                    }
                }
                if navigation.tabPaths[newTab]?.isEmpty == false {
                    navigation.tabPaths[newTab] = []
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
                if navigation.showAIAssistant {
                    navigation.showAIAssistant = false
                    navigation.selectedTab = .ai
                }
            } else {
                if navigation.selectedTab == .ai {
                    let target = navigation.lastNonAITab == .ai ? .dashboard : navigation.lastNonAITab
                    navigation.selectedTab = target
                    navigation.showAIAssistant = true
                } else if let pushed = navigation.tabPaths[navigation.selectedTab], !pushed.isEmpty {
                    navigation.tabPaths[navigation.selectedTab] = []
                    if navigation.secondaryStack.isEmpty {
                        navigation.secondaryStack = pushed
                    }
                }
            }
        }
        .onChange(of: app.pendingOpenAI) { _, pending in
            guard pending else { return }
            app.pendingOpenAI = false
            if isRegularWidth {
                navigation.showAIAssistant = false
                navigation.selectedTab = .ai
                navigation.tabPaths[.ai] = []
            } else {
                navigation.showAIAssistant = true
            }
        }
        .fullScreenCover(isPresented: Binding(
            get: { !isRegularWidth && navigation.showAIAssistant },
            set: { if !$0 { navigation.showAIAssistant = false } }
        )) {
            NavigationStack {
                AIAssistantView(conversation: app.conversation, showsCloseButton: true)
            }
        }
        .sheet(isPresented: Binding(
            get: { isRegularWidth && navigation.showAIAssistant },
            set: { if !$0 { navigation.showAIAssistant = false } }
        )) {
            NavigationStack {
                AIAssistantView(conversation: app.conversation, showsCloseButton: true)
            }
            .adaptiveSheetSizing(.page)
        }
        .sheet(isPresented: Binding(
            get: { !navigation.secondaryStack.isEmpty },
            set: { if !$0 { navigation.secondaryStack.removeAll() } }
        )) {
            if let rootPage = navigation.secondaryStack.first {
                NavigationStack(path: Binding(
                    get: { Array(navigation.secondaryStack.dropFirst()) },
                    set: { newTail in
                        navigation.secondaryStack = [rootPage] + newTail
                    }
                )) {
                    SecondaryHostView(page: rootPage)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) {
                                Button(L10n.t("关闭", "Close")) { navigation.secondaryStack.removeAll() }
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
            SessionBanner()
                .frame(maxWidth: 680)
                .padding(.top, 6)
                .zIndex(100)
        }
    }

    private func webBinding(inSecondary: Bool) -> Binding<WebContainerTarget?> {
        Binding(get: {
            (!navigation.secondaryStack.isEmpty) == inSecondary ? app.webTarget : nil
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
            aiTab
            dashboardTab
            timetableTab
            academicTab
            mineTab
        }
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

    private static let aiTabIconImage: UIImage? = {
        guard let source = UIImage(named: "Assistant") else { return nil }
        let side: CGFloat = 24
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: side, height: side))
        let rendered = renderer.image { _ in
            UIBezierPath(ovalIn: CGRect(x: 0, y: 0, width: side, height: side)).addClip()
            source.draw(in: CGRect(x: 0, y: 0, width: side, height: side))
        }
        return rendered.withRenderingMode(.alwaysOriginal)
    }()

    @MainActor
    private var aiTab: some TabContent<AppTab> {
        Tab(value: AppTab.ai) {
            NavigationStack(path: app.tabPathBinding(for: .ai)) {
                AIAssistantView(conversation: app.conversation, showsCloseButton: false)
                    .navigationDestination(for: SecondaryPage.self) { nextPage in
                        SecondaryHostView(page: nextPage)
                    }
            }
            .modifier(TabBarPlacementReporter())
            .accessibilityIdentifier("ai-entry")
        } label: {
            if let icon = Self.aiTabIconImage {
                Label {
                    Text(AppTab.ai.title)
                } icon: {
                    Image(uiImage: icon)
                }
            } else {
                Label(AppTab.ai.title, systemImage: AppTab.ai.icon)
            }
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
            AIAssistantView(conversation: app.conversation, showsCloseButton: false)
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
