import SwiftUI
import UIKit

// MARK: - PortalNewsView (教务动态)

struct PortalNewsView: View {
    @EnvironmentObject var app: AppState
    @State private var searchKeyword = ""
    @State private var selectedItem: PortalListItem?
    @State private var copiedMailbox = false

    private static let timeFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm"
        return f
    }()

    private var searchResults: [PortalListItem] {
        let kw = searchKeyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !kw.isEmpty else { return [] }
        let pool = app.portalNotices + app.portalNews + app.portalAchievements + app.portalInnovation + app.portalHot
        var seen = Set<String>()
        return pool.filter { item in
            item.title.localizedCaseInsensitiveContains(kw) && seen.insert(item.id).inserted
        }
    }

    var body: some View {
        GeometryReader { geo in
            let isTwoColumn = geo.size.width >= 760
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    heroCard

                    if !searchKeyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        sectionCard(title: L10n.t("搜索结果", "Search Results"), items: searchResults, emptyText: L10n.t("未找到匹配的公告，试试更短的关键词。", "No matching notices. Try a shorter keyword."))
                    }

                    if isTwoColumn {
                        HStack(alignment: .top, spacing: 14) {
                            VStack(spacing: 14) {
                                sectionCard(
                                    title: L10n.t("教务公告", "Academic Notices"),
                                    items: Array(app.portalNotices.prefix(6)),
                                    emptyText: L10n.t("暂无教务公告", "No academic notices"),
                                    seeAll: { app.pushSecondary(.portalAllNotices) }
                                )
                                sectionCard(
                                    title: L10n.t("教学新闻", "Academic News"),
                                    items: Array(app.portalNews.prefix(5)),
                                    emptyText: L10n.t("暂无教学新闻", "No academic news"),
                                    seeAll: { app.pushSecondary(.portalAllNews) }
                                )
                                if !app.portalAchievements.isEmpty {
                                    sectionCard(title: L10n.t("教学成果", "Teaching Achievements"), items: app.portalAchievements, emptyText: L10n.t("暂无内容", "No items"))
                                }
                            }
                            .frame(maxWidth: .infinity)

                            VStack(spacing: 14) {
                                usefulCard
                                if !app.portalInnovation.isEmpty {
                                    sectionCard(title: L10n.t("创新创业", "Innovation & Entrepreneurship"), items: app.portalInnovation, emptyText: L10n.t("暂无内容", "No items"))
                                }
                                if !app.portalHot.isEmpty {
                                    sectionCard(title: L10n.t("关于教务处", "About Academic Affairs"), items: app.portalHot, emptyText: L10n.t("暂无内容", "No items"))
                                }
                                mailboxCard
                            }
                            .frame(maxWidth: .infinity)
                        }
                    } else {
                        usefulCard

                        sectionCard(
                            title: L10n.t("教务公告", "Academic Notices"),
                            items: Array(app.portalNotices.prefix(6)),
                            emptyText: L10n.t("暂无教务公告", "No academic notices"),
                            seeAll: { app.pushSecondary(.portalAllNotices) }
                        )

                        sectionCard(
                            title: L10n.t("教学新闻", "Academic News"),
                            items: Array(app.portalNews.prefix(5)),
                            emptyText: L10n.t("暂无教学新闻", "No academic news"),
                            seeAll: { app.pushSecondary(.portalAllNews) }
                        )

                        if !app.portalAchievements.isEmpty {
                            sectionCard(title: L10n.t("教学成果", "Teaching Achievements"), items: app.portalAchievements, emptyText: L10n.t("暂无内容", "No items"))
                        }

                        if !app.portalInnovation.isEmpty {
                            sectionCard(title: L10n.t("创新创业", "Innovation & Entrepreneurship"), items: app.portalInnovation, emptyText: L10n.t("暂无内容", "No items"))
                        }

                        if !app.portalHot.isEmpty {
                            sectionCard(title: L10n.t("关于教务处", "About Academic Affairs"), items: app.portalHot, emptyText: L10n.t("暂无内容", "No items"))
                        }

                        mailboxCard
                    }

                    Text(L10n.t("以上信息均来自哈尔滨理工大学教务处门户公开栏目。", "Information above is sourced from public HRBUST Academic Affairs portal feeds."))
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                        .frame(maxWidth: .infinity, alignment: .center)
                }
                .adaptiveReadableWidth(1120)
                .padding(16)
                .adaptiveScrollBottomPadding(compact: 112, regular: 28)
            }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(L10n.t("教务动态", "Academic News"))
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await app.loadPortal() }
        .task {
            if app.portalNotices.isEmpty && app.portalNews.isEmpty {
                await app.loadPortal()
            }
        }
        .sheet(item: $selectedItem) { item in
            PortalArticleSheet(item: item)
        }
    }

    private var heroCard: some View {
        TintedCard(tint: AppTheme.brand, padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(L10n.t("教务处公开门户", "Academic Affairs Public Portal")).font(.title3.bold())
                        Text(L10n.t("公告、教学新闻与成果动态", "Notices, news, and teaching highlights")).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button {
                        Task { await app.loadPortal() }
                    } label: {
                        if app.portalLoading { ProgressView().controlSize(.small) }
                        else { Image(systemName: "arrow.clockwise") }
                    }
                }
                HStack(spacing: 8) {
                    StatusPill(text: app.portalUpdatedAt.map { L10n.isEnglish ? "Updated \(Self.timeFormatter.string(from: $0))" : "更新于 \(Self.timeFormatter.string(from: $0))" } ?? L10n.t("尚未更新", "Not updated"), color: AppTheme.brand)
                    StatusPill(text: L10n.t("免登录", "No Sign-In"), color: AppTheme.emerald)
                }
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField(L10n.t("搜索教务公告关键词", "Search notices"), text: $searchKeyword)
                    if !searchKeyword.isEmpty {
                        Button { searchKeyword = "" } label: {
                            Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                        }
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(Color(.secondarySystemGroupedBackground), in: Capsule())

                HStack(spacing: 8) {
                    quickPill(L10n.t("教务资料", "Downloads"), systemImage: "books.vertical.fill") {
                        app.pushSecondary(.portalFiles)
                    }
                    quickPill(L10n.t("全部公告", "All Notices"), systemImage: "megaphone.fill") {
                        app.pushSecondary(.portalAllNotices)
                    }
                    quickPill(L10n.t("全部新闻", "All News"), systemImage: "newspaper.fill") {
                        app.pushSecondary(.portalAllNews)
                    }
                }
            }
        }
    }

    private func quickPill(_ title: String, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.caption2.weight(.semibold))
                .foregroundStyle(.primary)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(Color(.secondarySystemGroupedBackground), in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private var usefulCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text(L10n.t("常用资料", "Common Resources")).font(.headline)
                ForEach(PortalCatalog.usefulArticles) { article in
                    Button {
                        selectedItem = PortalListItem(
                            articleId: article.id,
                            columnId: "useful",
                            title: article.title,
                            date: "",
                            href: "infoSingleArticle.do?articleId=\(article.id)",
                            external: false,
                            column: "常用资料"
                        )
                    } label: {
                        HStack {
                            Text(article.title)
                                .font(.subheadline)
                                .foregroundStyle(.primary)
                            Spacer()
                            StatusPill(text: article.tag, color: AppTheme.brand)
                        }
                        .padding(.vertical, 4)
                    }
                    .buttonStyle(.plain)
                    if article.id != PortalCatalog.usefulArticles.last?.id { Divider() }
                }
            }
        }
    }

    private func sectionCard(title: String, items: [PortalListItem], emptyText: String, seeAll: (() -> Void)? = nil) -> some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(title).font(.headline)
                    Spacer()
                    if let seeAll {
                        Button(L10n.t("查看全部", "See All"), action: seeAll)
                            .font(.caption.weight(.semibold))
                    }
                }
                if app.portalLoading && items.isEmpty {
                    ProgressView().frame(maxWidth: .infinity, minHeight: 44)
                } else if items.isEmpty {
                    Text(emptyText).font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(items) { item in
                        Button {
                            selectedItem = item
                        } label: {
                            HStack(alignment: .top, spacing: 8) {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(item.title)
                                        .font(.subheadline)
                                        .foregroundStyle(.primary)
                                        .lineLimit(2)
                                        .multilineTextAlignment(.leading)
                                    if item.external {
                                        Label(L10n.t("校级新闻网", "University News"), systemImage: "arrow.up.right.square")
                                            .font(.caption2)
                                            .foregroundStyle(AppTheme.brand)
                                    }
                                }
                                Spacer()
                                Text(item.date.suffix(5))
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            .padding(.vertical, 3)
                        }
                        .buttonStyle(.plain)
                        if item.id != items.last?.id { Divider() }
                    }
                }
            }
        }
    }

    private var mailboxCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                Text(L10n.t("教务处处长信箱", "Dean's Mailbox")).font(.headline)
                Text(L10n.t("公开部门邮箱，用于反馈教学管理与课程安排问题。", "Public office email for teaching and scheduling feedback."))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                HStack {
                    Label(PortalCatalog.mailbox, systemImage: "envelope.fill")
                        .font(.subheadline.monospaced())
                    Spacer()
                    Button(copiedMailbox ? L10n.t("已复制", "Copied") : L10n.t("复制", "Copy")) {
                        UIPasteboard.general.string = PortalCatalog.mailbox
                        copiedMailbox = true
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                }
            }
        }
    }
}

// MARK: - PortalFilesView (教务资料)

struct PortalFilesView: View {
    @EnvironmentObject var app: AppState
    @State private var selectedItem: PortalListItem?

    var body: some View {
        GeometryReader { geo in
            let isTwoColumn = geo.size.width >= 760
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    TintedCard(tint: .indigo, padding: 16) {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(L10n.t("教务资料", "Academic Downloads")).font(.title3.bold())
                            Text(L10n.t("资料下载、常用资料与机构制度", "Forms, templates, and official policies")).font(.caption).foregroundStyle(.secondary)
                            Button {
                                app.pushSecondary(.portalNews)
                            } label: {
                                Label(L10n.t("切换到教务动态", "Go to Academic News"), systemImage: "megaphone.fill")
                            }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                        }
                    }

                    if isTwoColumn {
                        HStack(alignment: .top, spacing: 14) {
                            downloadsCard
                                .frame(maxWidth: .infinity)
                            staticPagesCard
                                .frame(maxWidth: .infinity)
                        }
                    } else {
                        downloadsCard
                        staticPagesCard
                    }
                }
                .adaptiveReadableWidth(1120)
                .padding(16)
                .adaptiveScrollBottomPadding(compact: 112, regular: 28)
            }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(L10n.t("教务资料", "Academic Downloads"))
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await app.loadPortalDownloads() }
        .task { await app.loadPortalDownloads() }
        .sheet(item: $selectedItem) { item in
            PortalArticleSheet(item: item)
        }
    }

    private var downloadsCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text(L10n.t("资料下载", "Downloads")).font(.headline)
                if app.portalDownloadGroups.isEmpty {
                    ForEach(app.portalFiles) { item in
                        fileRow(item)
                    }
                    if app.portalFiles.isEmpty {
                        Text(L10n.t("暂无可展示资料，下拉刷新重试。", "No files available. Pull to refresh.")).font(.caption).foregroundStyle(.secondary)
                    }
                } else {
                    ForEach(app.portalDownloadGroups.keys.sorted(), id: \.self) { groupName in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(groupName).font(.subheadline.weight(.semibold)).foregroundStyle(AppTheme.brand)
                            ForEach(app.portalDownloadGroups[groupName] ?? []) { item in
                                fileRow(item)
                            }
                        }
                        .padding(10)
                        .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                }
            }
        }
    }

    private var staticPagesCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text(L10n.t("机构与制度", "Office & Policies")).font(.headline)
                ForEach(PortalCatalog.staticPages) { page in
                    Button {
                        selectedItem = PortalListItem(
                            articleId: "",
                            columnId: "\(page.columnId)",
                            title: page.name,
                            date: "",
                            href: "info.do?columnId=\(page.columnId)",
                            external: false,
                            column: page.name
                        )
                    } label: {
                        HStack(spacing: 12) {
                            IconTile(systemImage: "doc.text.fill", tint: .indigo, size: 36)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(page.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                                Text(page.summary).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.right").font(.caption2).foregroundStyle(.tertiary)
                        }
                        .padding(.vertical, 3)
                    }
                    .buttonStyle(.plain)
                    if page.id != PortalCatalog.staticPages.last?.id { Divider() }
                }
            }
        }
    }

    private func fileRow(_ item: PortalListItem) -> some View {
        Button {
            selectedItem = item
        } label: {
            HStack(spacing: 8) {
                Image(systemName: "doc.fill").foregroundStyle(.indigo)
                Text(item.title)
                    .font(.subheadline)
                    .foregroundStyle(.primary)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                Spacer()
                Text(item.date.suffix(5))
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            .padding(.vertical, 3)
        }
        .buttonStyle(.plain)
    }
}

// MARK: - PortalAllArticlesView (三级页面：全部公告 / 全部新闻)

struct PortalAllArticlesView: View {
    @EnvironmentObject var app: AppState
    let title: String
    let columnId: Int
    let items: [PortalListItem]
    @State private var selectedItem: PortalListItem?

    var body: some View {
        List {
            Section {
                HStack {
                    Text(L10n.isEnglish ? "\(items.count) items" : "共 \(items.count) 条")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    Spacer()
                    Button {
                        app.webTarget = WebContainerTarget(
                            url: "http://jwzx.hrbust.edu.cn/homepage/info.do?columnId=\(columnId)",
                            title: title
                        )
                    } label: {
                        Label(L10n.t("官网", "Website"), systemImage: "safari")
                            .font(.caption.weight(.semibold))
                    }
                }
            }
            if items.isEmpty {
                ContentUnavailableView(L10n.t("该栏目暂无可展示内容", "No articles in this section"), systemImage: "doc.text")
            } else {
                Section {
                    ForEach(items) { item in
                        Button {
                            selectedItem = item
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(item.title)
                                    .font(.subheadline)
                                    .foregroundStyle(.primary)
                                HStack {
                                    if !item.date.isEmpty {
                                        Text(item.date).font(.caption).foregroundStyle(.secondary)
                                    }
                                    if item.external {
                                        StatusPill(text: L10n.t("校级新闻网", "University News"), color: AppTheme.brand)
                                    }
                                }
                            }
                            .padding(.vertical, 2)
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .adaptiveListReadableMargins(maxWidth: 820, compactBottom: 108, regularBottom: 28)
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $selectedItem) { item in
            PortalArticleSheet(item: item)
        }
    }
}

// MARK: - PortalArticleSheet (真实正文加载，修复非演示模式仍走 MockData 的问题)

struct PortalArticleSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    let item: PortalListItem

    @State private var loading = true
    @State private var article: PortalArticle?
    @State private var errorText = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if loading {
                        ProgressView(L10n.t("正在读取正文…", "Loading article…"))
                            .frame(maxWidth: .infinity, minHeight: 160)
                    } else if let article {
                        HStack(spacing: 8) {
                            StatusPill(text: article.date.ifEmpty(L10n.t("教务处门户", "Academic Portal")), color: AppTheme.brand)
                            if !article.views.isEmpty {
                                Text(L10n.isEnglish ? "Views \(article.views)" : "浏览 \(article.views)").font(.caption2).foregroundStyle(.secondary)
                            }
                        }
                        Text(article.title.ifEmpty(item.title))
                            .font(.title3.bold())
                        if !article.note.isEmpty {
                            Text(article.note)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Divider()
                        Text(article.body.isEmpty ? L10n.t("该文章正文无法在应用内解析，请打开原文查看。", "Unable to parse this article in-app. Open the original page instead.") : article.body)
                            .font(.body)
                            .textSelection(.enabled)

                        if !article.attachments.isEmpty {
                            Divider()
                            Text(L10n.isEnglish ? "Attachments (\(article.attachments.count))" : "附件（\(article.attachments.count)）")
                                .font(.headline)
                            ForEach(article.attachments) { file in
                                Button {
                                    let resolved = app.http.resolve(file.href)?.absoluteString ?? file.href
                                    app.webTarget = WebContainerTarget(url: resolved, title: file.name)
                                } label: {
                                    HStack {
                                        Image(systemName: "paperclip").foregroundStyle(AppTheme.brand)
                                        Text(file.name).font(.subheadline).lineLimit(2)
                                        Spacer()
                                        Image(systemName: "arrow.up.right.square").font(.caption)
                                    }
                                    .padding(10)
                                    .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if !article.sourceUrl.isEmpty {
                            Button {
                                app.webTarget = WebContainerTarget(url: article.sourceUrl, title: article.title)
                            } label: {
                                Label(L10n.t("在内置浏览器打开原文", "Open Original in Browser"), systemImage: "safari")
                                    .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.bordered)
                            .padding(.top, 8)
                        }
                    } else {
                        VStack(spacing: 12) {
                            Text(L10n.isEnglish ? "Failed to load: \(errorText)" : "加载失败：\(errorText)")
                                .font(.subheadline)
                                .foregroundStyle(.red)
                            Button(L10n.t("重新加载", "Retry")) { Task { await load() } }
                                .buttonStyle(.borderedProminent)
                        }
                        .frame(maxWidth: .infinity, minHeight: 160)
                    }
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle(L10n.t("正文", "Article"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("关闭", "Close")) { dismiss() }
                }
            }
            .task { await load() }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.page)
    }

    private func load() async {
        loading = true
        errorText = ""
        defer { loading = false }
        let result = await app.loadPortalArticle(for: item)
        switch result {
        case .success(let parsed):
            article = parsed
        case .failure(let error):
            errorText = error.localizedDescription
        }
    }
}
