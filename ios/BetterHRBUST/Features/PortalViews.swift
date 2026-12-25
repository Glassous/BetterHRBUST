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
                        sectionCard(title: "搜索结果", items: searchResults, emptyText: "未找到匹配的公告，试试更短的关键词。")
                    }

                    if isTwoColumn {
                        HStack(alignment: .top, spacing: 14) {
                            VStack(spacing: 14) {
                                sectionCard(
                                    title: "教务公告",
                                    items: Array(app.portalNotices.prefix(6)),
                                    emptyText: "暂无教务公告",
                                    seeAll: { app.pushSecondary(.portalAllNotices) }
                                )
                                sectionCard(
                                    title: "教学新闻",
                                    items: Array(app.portalNews.prefix(5)),
                                    emptyText: "暂无教学新闻",
                                    seeAll: { app.pushSecondary(.portalAllNews) }
                                )
                                if !app.portalAchievements.isEmpty {
                                    sectionCard(title: "教学成果", items: app.portalAchievements, emptyText: "暂无内容")
                                }
                            }
                            .frame(maxWidth: .infinity)

                            VStack(spacing: 14) {
                                usefulCard
                                if !app.portalInnovation.isEmpty {
                                    sectionCard(title: "创新创业", items: app.portalInnovation, emptyText: "暂无内容")
                                }
                                if !app.portalHot.isEmpty {
                                    sectionCard(title: "关于教务处", items: app.portalHot, emptyText: "暂无内容")
                                }
                                mailboxCard
                            }
                            .frame(maxWidth: .infinity)
                        }
                    } else {
                        usefulCard

                        sectionCard(
                            title: "教务公告",
                            items: Array(app.portalNotices.prefix(6)),
                            emptyText: "暂无教务公告",
                            seeAll: { app.pushSecondary(.portalAllNotices) }
                        )

                        sectionCard(
                            title: "教学新闻",
                            items: Array(app.portalNews.prefix(5)),
                            emptyText: "暂无教学新闻",
                            seeAll: { app.pushSecondary(.portalAllNews) }
                        )

                        if !app.portalAchievements.isEmpty {
                            sectionCard(title: "教学成果", items: app.portalAchievements, emptyText: "暂无内容")
                        }

                        if !app.portalInnovation.isEmpty {
                            sectionCard(title: "创新创业", items: app.portalInnovation, emptyText: "暂无内容")
                        }

                        if !app.portalHot.isEmpty {
                            sectionCard(title: "关于教务处", items: app.portalHot, emptyText: "暂无内容")
                        }

                        mailboxCard
                    }

                    Text("以上信息均来自哈尔滨理工大学教务处门户公开栏目。")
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
        .navigationTitle("教务动态")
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
                        Text("教务处公开门户").font(.title3.bold())
                        Text("公告、教学新闻与成果动态").font(.caption).foregroundStyle(.secondary)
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
                    StatusPill(text: app.portalUpdatedAt.map { "更新于 \(Self.timeFormatter.string(from: $0))" } ?? "尚未更新", color: AppTheme.brand)
                    StatusPill(text: "免登录", color: AppTheme.emerald)
                }
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("搜索教务公告关键词", text: $searchKeyword)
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
                    quickPill("教务资料", systemImage: "books.vertical.fill") {
                        app.pushSecondary(.portalFiles)
                    }
                    quickPill("全部公告", systemImage: "megaphone.fill") {
                        app.pushSecondary(.portalAllNotices)
                    }
                    quickPill("全部新闻", systemImage: "newspaper.fill") {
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
                Text("常用资料").font(.headline)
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
                        Button("查看全部", action: seeAll)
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
                                        Label("校级新闻网", systemImage: "arrow.up.right.square")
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
                Text("教务处处长信箱").font(.headline)
                Text("公开部门邮箱，用于反馈教学管理与课程安排问题。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                HStack {
                    Label(PortalCatalog.mailbox, systemImage: "envelope.fill")
                        .font(.subheadline.monospaced())
                    Spacer()
                    Button(copiedMailbox ? "已复制" : "复制") {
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
                            Text("教务资料").font(.title3.bold())
                            Text("资料下载、常用资料与机构制度").font(.caption).foregroundStyle(.secondary)
                            Button {
                                app.pushSecondary(.portalNews)
                            } label: {
                                Label("切换到教务动态", systemImage: "megaphone.fill")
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
        .navigationTitle("教务资料")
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
                Text("资料下载").font(.headline)
                if app.portalDownloadGroups.isEmpty {
                    ForEach(app.portalFiles) { item in
                        fileRow(item)
                    }
                    if app.portalFiles.isEmpty {
                        Text("暂无可展示资料，下拉刷新重试。").font(.caption).foregroundStyle(.secondary)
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
                Text("机构与制度").font(.headline)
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
                    Text("共 \(items.count) 条")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    Spacer()
                    Button {
                        app.webTarget = WebContainerTarget(
                            url: "http://jwzx.hrbust.edu.cn/homepage/info.do?columnId=\(columnId)",
                            title: title
                        )
                    } label: {
                        Label("官网", systemImage: "safari")
                            .font(.caption.weight(.semibold))
                    }
                }
            }
            if items.isEmpty {
                ContentUnavailableView("该栏目暂无可展示内容", systemImage: "doc.text")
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
                                        StatusPill(text: "校级新闻网", color: AppTheme.brand)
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
                        ProgressView("正在读取正文…")
                            .frame(maxWidth: .infinity, minHeight: 160)
                    } else if let article {
                        HStack(spacing: 8) {
                            StatusPill(text: article.date.ifEmpty("教务处门户"), color: AppTheme.brand)
                            if !article.views.isEmpty {
                                Text("浏览 \(article.views)").font(.caption2).foregroundStyle(.secondary)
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
                        Text(article.body.isEmpty ? "该文章正文无法在应用内解析，请打开原文查看。" : article.body)
                            .font(.body)
                            .textSelection(.enabled)

                        if !article.attachments.isEmpty {
                            Divider()
                            Text("附件（\(article.attachments.count)）")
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
                                Label("在内置浏览器打开原文", systemImage: "safari")
                                    .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.bordered)
                            .padding(.top, 8)
                        }
                    } else {
                        VStack(spacing: 12) {
                            Text("加载失败：\(errorText)")
                                .font(.subheadline)
                                .foregroundStyle(.red)
                            Button("重新加载") { Task { await load() } }
                                .buttonStyle(.borderedProminent)
                        }
                        .frame(maxWidth: .infinity, minHeight: 160)
                    }
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle("正文")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("关闭") { dismiss() }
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
