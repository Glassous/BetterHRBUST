import PhotosUI
import SwiftUI
import UIKit

struct AIAssistantView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    var showsCloseButton: Bool = true

    @State private var input = ""
    @State private var isResponding = false
    @State private var activeTask: Task<Void, Never>?
    @State private var showSettings = false
    @State private var showHistory = false
    @State private var showHistoryPane = true
    @State private var showPhotoPicker = false
    @State private var pickerItem: PhotosPickerItem?
    @State private var pendingImage: UIImage?
    @State private var messageImages: [UUID: UIImage] = [:]
    @State private var showVoiceHint = false

    private let suggestions: [(title: String, subtitle: String, icon: String, tint: Color, prompt: String, action: String)] = [
        ("学业进度", "查 GPA、学位绩点和已修学分", "graduationcap.fill", AppTheme.brand, "帮我查一下现在的必修课 GPA、学位绩点和学分完成进度", "prompt"),
        ("今明课表", "几点上课？在哪间教室？", "calendar", .teal, "今天和明天都有什么课？几点在哪个教室？", "prompt"),
        ("近期考试", "查考试时间和考场", "list.clipboard.fill", .orange, "帮我查一下最近有哪些考试安排、时间和考场", "prompt"),
        ("一句话加课", "本周四下午 1:30 加一节算法课", "calendar.badge.plus", .purple, "帮我在本周周四下午1点半的时候加一节算法课", "prompt"),
        ("识别截图", "从通知中提取调课、补课信息", "photo", .blue, "", "image"),
        ("语音提问", "使用键盘听写或文字输入", "mic.fill", .pink, "", "voice")
    ]

    private var isRegularWidth: Bool {
        horizontalSizeClass == .regular
    }

    var body: some View {
        VStack(spacing: 0) {
            AppStatusBannerBar()
            GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let canShowInlineHistory = (isRegularWidth && geo.size.width >= 760) || reserved.hasActiveDivision

            Group {
                if canShowInlineHistory && showHistoryPane {
                    AdaptiveSplitArrangement(
                        spacing: 0,
                        preferSideBySide: true,
                        hasActiveDivision: reserved.hasActiveDivision,
                        secondaryFixedWidth: geo.size.width >= 1040 ? 300 : 260,
                        secondaryLeadingWhenSideBySide: true
                    ) {
                        chatCanvas
                    } secondary: {
                        inlineHistoryPane
                    }
                } else {
                    chatCanvas
                }
            }
            .toolbar {
                if showsCloseButton {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("关闭") { dismiss() }
                    }
                }
                ToolbarItemGroup(placement: .topBarTrailing) {
                    if !app.aiMessages.isEmpty {
                        Button {
                            startNewChat()
                        } label: {
                            Image(systemName: "square.and.pencil")
                        }
                        .accessibilityLabel("新建对话")
                    }
                    Button {
                        if canShowInlineHistory {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                showHistoryPane.toggle()
                            }
                        } else {
                            showHistory = true
                        }
                    } label: {
                        Image(systemName: canShowInlineHistory ? "sidebar.left" : "clock.arrow.circlepath")
                    }
                    .accessibilityLabel(canShowInlineHistory ? "切换历史会话栏" : "历史记录")
                    Button {
                        showSettings = true
                    } label: {
                        Image(systemName: "slider.horizontal.3")
                    }
                    .accessibilityLabel("AI 模型设置")
                }
            }
        }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("AI 教务助手")
        .navigationBarTitleDisplayMode(.inline)
        .photosPicker(isPresented: $showPhotoPicker, selection: $pickerItem, matching: .images)
        .onChange(of: pickerItem) { _, item in
            Task {
                if let data = try? await item?.loadTransferable(type: Data.self),
                   let image = UIImage(data: data) {
                    pendingImage = image
                }
            }
        }
        .sheet(isPresented: $showSettings) {
            AISettingsSheet()
        }
        .sheet(isPresented: $showHistory) {
            AIHistorySheet(onSelect: { session in
                app.activeAISessionId = session.id
                app.aiMessages = session.messages
                showHistory = false
            }, onNewChat: {
                startNewChat()
                showHistory = false
            })
        }
        .alert("语音输入提示", isPresented: $showVoiceHint) {
            Button("知道了", role: .cancel) {}
        } message: {
            Text("可直接点击下方输入框右侧系统键盘的麦克风按钮进行语音听写。")
        }
    }

    private var chatCanvas: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 14) {
                    if app.aiMessages.isEmpty {
                        emptyState
                    } else {
                        ForEach(app.aiMessages) { msg in
                            messageRow(msg)
                                .id(msg.id)
                        }
                    }
                    Color.clear.frame(height: 8).id("bottom-anchor")
                }
                .adaptiveReadableWidth(780)
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
            }
            .onChange(of: app.aiMessages.count) { _, _ in
                withAnimation(.easeOut(duration: 0.2)) {
                    proxy.scrollTo("bottom-anchor", anchor: .bottom)
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .safeAreaInset(edge: .bottom, spacing: 0) {
            composerDock
        }
    }

    private var inlineHistoryPane: some View {
        VStack(spacing: 0) {
            HStack {
                Text("历史对话")
                    .font(.headline)
                Spacer()
                Button {
                    startNewChat()
                } label: {
                    Label("新对话", systemImage: "plus")
                        .font(.caption.weight(.semibold))
                }
                .buttonStyle(.bordered)
                .controlSize(.mini)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(Color(.secondarySystemGroupedBackground))

            Divider()

            if app.aiSessions.isEmpty {
                ContentUnavailableView(
                    "暂无历史记录",
                    systemImage: "bubble.left.and.bubble.right",
                    description: Text("已成功回复的对话会自动保存在本机")
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView {
                    LazyVStack(spacing: 8) {
                        ForEach(app.aiSessions) { session in
                            let isCurrent = session.id == app.activeAISessionId
                            Button {
                                app.activeAISessionId = session.id
                                app.aiMessages = session.messages
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    HStack {
                                        Text(session.title)
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(.primary)
                                            .lineLimit(1)
                                        Spacer()
                                        if isCurrent {
                                            StatusPill(text: "当前", color: AppTheme.brand)
                                        }
                                    }
                                    Text(session.preview)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(2)
                                        .multilineTextAlignment(.leading)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(12)
                                .background(
                                    isCurrent ? AppTheme.brand.opacity(0.14) : Color(.secondarySystemGroupedBackground),
                                    in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                                )
                            }
                            .buttonStyle(.plain)
                            .contextMenu {
                                Button(role: .destructive) {
                                    app.aiSessions.removeAll { $0.id == session.id }
                                    if app.activeAISessionId == session.id {
                                        app.activeAISessionId = nil
                                        app.aiMessages = []
                                    }
                                    app.persistAISessions()
                                } label: {
                                    Label("删除对话", systemImage: "trash")
                                }
                            }
                        }
                    }
                    .padding(12)
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .overlay(alignment: .trailing) {
            Divider()
        }
    }

    // MARK: - Empty State

    private var emptyState: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(spacing: 8) {
                Image("Mascot")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 64, height: 64)
                Text("BetterHRBUST AI")
                    .font(.title2.bold())
                #if DEBUG
                Text(app.isDemoMode ? "演示模式下提供本地智能回复；配置 DeepSeek Key 后支持在线对话。" : "基于本地教务缓存回答课表、成绩、考试与学习规划问题。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                #else
                Text("基于本地教务缓存回答课表、成绩、考试与学习规划问题。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                #endif
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 12)
            .padding(.bottom, 4)

            if !app.aiKeyConfigured && !app.isDemoMode {
                Button {
                    showSettings = true
                } label: {
                    TintedCard(tint: AppTheme.brand, padding: 14) {
                        HStack(spacing: 12) {
                            IconTile(systemImage: "key.fill", tint: AppTheme.brand, size: 38)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("配置 DeepSeek API Key")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.primary)
                                Text("密钥仅保存在本机 Keychain")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.secondary)
                        }
                    }
                }
                .buttonStyle(.plain)
            }

            LazyVGrid(
                columns: Array(repeating: GridItem(.flexible(), spacing: 12), count: isRegularWidth ? 3 : 2),
                spacing: 12
            ) {
                ForEach(suggestions, id: \.title) { item in
                    Button {
                        handleSuggestion(item)
                    } label: {
                        GlassCard(padding: 14) {
                            VStack(alignment: .leading, spacing: 8) {
                                IconTile(systemImage: item.icon, tint: item.tint, size: 38)
                                Text(item.title)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.primary)
                                Text(item.subtitle)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(2)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func handleSuggestion(_ item: (title: String, subtitle: String, icon: String, tint: Color, prompt: String, action: String)) {
        switch item.action {
        case "image":
            showPhotoPicker = true
        case "voice":
            showVoiceHint = true
        default:
            if !app.isDemoMode && !app.aiKeyConfigured {
                showSettings = true
                return
            }
            send(text: item.prompt)
        }
    }

    // MARK: - Message Bubbles

    @ViewBuilder
    private func messageRow(_ msg: AIMessage) -> some View {
        if msg.role == "user" {
            HStack {
                Spacer(minLength: isRegularWidth ? 120 : 48)
                VStack(alignment: .trailing, spacing: 8) {
                    if let img = messageImages[msg.id] {
                        Image(uiImage: img)
                            .resizable()
                            .scaledToFit()
                            .frame(maxHeight: 180)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    } else if msg.hadImage {
                        Label("已附带一张图片", systemImage: "photo")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Text(msg.text)
                        .font(.body)
                        .foregroundStyle(.primary)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(AppTheme.brand.opacity(0.16), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            }
        } else if msg.isError {
            TintedCard(tint: .red, padding: 14, cornerRadius: 16) {
                VStack(alignment: .leading, spacing: 8) {
                    Label(msg.text, systemImage: "exclamationmark.triangle.fill")
                        .font(.subheadline)
                        .foregroundStyle(.red)
                    Button("去设置") { showSettings = true }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                }
            }
        } else {
            VStack(alignment: .leading, spacing: 8) {
                if !msg.toolTraces.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(msg.toolTraces) { trace in
                                HStack(spacing: 4) {
                                    if trace.isRunning {
                                        ProgressView().controlSize(.mini)
                                    } else {
                                        Image(systemName: trace.isError ? "xmark.circle.fill" : "checkmark.circle.fill")
                                            .font(.caption2)
                                            .foregroundStyle(trace.isError ? .red : AppTheme.emerald)
                                    }
                                    Text(trace.summary.isEmpty ? trace.label : "\(trace.label) · \(trace.summary)")
                                        .font(.caption2.weight(.medium))
                                }
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(Color(.tertiarySystemGroupedBackground), in: Capsule())
                            }
                        }
                    }
                }
                if msg.text.isEmpty && isResponding {
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small)
                        Text("正在思考并整理回复…")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                } else {
                    Text(markdownText(msg.text))
                        .font(.body)
                        .textSelection(.enabled)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.horizontal, 4)
        }
    }

    private func markdownText(_ raw: String) -> AttributedString {
        (try? AttributedString(markdown: raw, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace))) ?? AttributedString(raw)
    }

    // MARK: - Composer Dock

    private var composerDock: some View {
        VStack(spacing: 8) {
            if let image = pendingImage {
                HStack(spacing: 10) {
                    Image(uiImage: image)
                        .resizable()
                        .scaledToFill()
                        .frame(width: 44, height: 44)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("已选图片（将随消息发送）")
                            .font(.caption.weight(.semibold))
                        Text("可补充说明，或直接点击发送")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button {
                        pendingImage = nil
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(10)
                .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .padding(.horizontal, 12)
            }

            HStack(alignment: .bottom, spacing: 8) {
                Button {
                    showPhotoPicker = true
                } label: {
                    Image(systemName: "photo")
                        .font(.body.weight(.medium))
                        .frame(width: 36, height: 36)
                        .background(Color(.tertiarySystemFill), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("选择图片")

                TextField("问 GPA、查课、调课，或发截图…", text: $input, axis: .vertical)
                    .lineLimit(1...5)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 20, style: .continuous))

                if isResponding {
                    Button {
                        activeTask?.cancel()
                        isResponding = false
                    } label: {
                        Image(systemName: "stop.fill")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(width: 36, height: 36)
                            .background(Color.red, in: Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("停止生成")
                } else {
                    Button {
                        send(text: input)
                    } label: {
                        Image(systemName: "arrow.up")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(width: 36, height: 36)
                            .background(canSend ? AppTheme.brand : Color.gray.opacity(0.4), in: Circle())
                    }
                    .buttonStyle(.plain)
                    .disabled(!canSend)
                    .accessibilityLabel("发送")
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
        }
        .adaptiveReadableWidth(780)
        .background(.bar)
    }

    private var canSend: Bool {
        !input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || pendingImage != nil
    }

    // MARK: - Actions

    private func startNewChat() {
        activeTask?.cancel()
        isResponding = false
        app.activeAISessionId = nil
        app.aiMessages = []
        pendingImage = nil
    }

    private func send(text rawText: String) {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        let image = pendingImage
        guard !trimmed.isEmpty || image != nil else { return }
        let userText = trimmed.isEmpty ? "请帮我识别这张图片的内容" : trimmed
        input = ""
        pendingImage = nil

        let userMsg = AIMessage(role: "user", text: userText, hadImage: image != nil)
        if let image { messageImages[userMsg.id] = image }
        app.aiMessages.append(userMsg)

        isResponding = true
        activeTask = Task {
            await respond(to: userText, hasImage: image != nil)
            isResponding = false
            saveCurrentSession()
        }
    }

    private func respond(to text: String, hasImage: Bool) async {
        if app.isDemoMode || !app.aiKeyConfigured {
            let reply = buildLocalReply(for: text, hasImage: hasImage)
            let trace = AIToolTrace(label: "查询本地教务数据", summary: "已完成", isRunning: false, isError: false)
            app.aiMessages.append(AIMessage(role: "assistant", text: reply, toolTraces: [trace]))
            return
        }

        let placeholderId = UUID()
        let runningTrace = AIToolTrace(label: "整理本地教务上下文", summary: "", isRunning: true, isError: false)
        app.aiMessages.append(AIMessage(id: placeholderId, role: "assistant", text: "", toolTraces: [runningTrace]))

        let context = buildContextSummary()
        do {
            let reply = try await requestOpenAICompatible(userText: text, context: context)
            if let idx = app.aiMessages.firstIndex(where: { $0.id == placeholderId }) {
                app.aiMessages[idx].text = reply
                app.aiMessages[idx].toolTraces = [AIToolTrace(label: "整理本地教务上下文", summary: "已完成", isRunning: false, isError: false)]
            }
        } catch {
            if Task.isCancelled { return }
            if let idx = app.aiMessages.firstIndex(where: { $0.id == placeholderId }) {
                app.aiMessages.remove(at: idx)
            }
            app.aiMessages.append(AIMessage(role: "assistant", text: "请求失败：\(error.localizedDescription)", isError: true))
        }
    }

    private func buildLocalReply(for text: String, hasImage: Bool) -> String {
        if hasImage {
            return "已收到图片。如需真实识别通知截图，请在右上角「设置」中填写 DeepSeek API Key（支持视觉模型），或在课表页直接添加/调整课程。"
        }
        if text.contains("成绩") || text.contains("GPA") || text.contains("绩点") || text.contains("学分") {
            let s = app.stats
            return String(format: "**学业概览（本地缓存）**\n\n- 必修课 GPA：**%.2f / 5.0**\n- 加权均分：**%.1f**\n- 已获学分：**%@ / %@**\n- 学位绩点：**%.2f**（%@）\n- 挂科门数：**%d 门**", s.gpa, s.weightedAvg, formatCleanNumber(app.credits.earnedTotal), formatCleanNumber(app.credits.requiredTotal), s.degree.gpa, s.degree.qualified ? "达标" : "未达标", s.failedCount)
        }
        if text.contains("考试") || text.contains("考场") {
            let upcoming = app.upcomingExams
            if upcoming.isEmpty { return "目前没有待考安排，可以在「学业 → 考试日程 → 全部考试」查看历史考试。" }
            let lines = upcoming.prefix(5).map { "- **\($0.courseName)**：\($0.time) · \($0.location)（\($0.countdownDays) 天后）" }
            return "**近期考试安排（共 \(upcoming.count) 门）**\n\n" + lines.joined(separator: "\n")
        }
        if text.contains("课") || text.contains("今天") || text.contains("明天") {
            let today = TimetableLogic.todayDayOfWeek()
            let tomorrow = today == 7 ? 1 : today + 1
            let todayCells = app.effectiveCells(week: app.currentWeek).filter { $0.day == today && !$0.isMovedOut && !$0.isCancelled }.sorted { $0.sectionIndex < $1.sectionIndex }
            let tomorrowCells = app.effectiveCells(week: app.currentWeek).filter { $0.day == tomorrow && !$0.isMovedOut && !$0.isCancelled }.sorted { $0.sectionIndex < $1.sectionIndex }
            let todayText = todayCells.isEmpty ? "今日无课" : todayCells.map { "- 第\($0.sectionIndex)大节 **\($0.courseName)**（\($0.location)）" }.joined(separator: "\n")
            let tomorrowText = tomorrowCells.isEmpty ? "明日无课" : tomorrowCells.map { "- 第\($0.sectionIndex)大节 **\($0.courseName)**（\($0.location)）" }.joined(separator: "\n")
            return "**第 \(app.currentWeek) 周课表摘要**\n\n**今天**\n\(todayText)\n\n**明天**\n\(tomorrowText)"
        }
        #if DEBUG
        if app.isDemoMode {
            return "已收到你的问题。当前为演示模式，不会调用外部 AI 服务；在右上角「设置」填入 DeepSeek API Key 后，即可启用真实在线对话。"
        }
        #endif
        return "尚未配置 API Key，请点击右上角「设置」填写 DeepSeek API Key。"
    }

    private func buildContextSummary() -> String {
        var lines: [String] = []
        lines.append("当前教学周：第 \(app.currentWeek) 周（共 \(app.semesterTotalWeeks) 周）")
        if app.aiSettings.allowProfileAccess {
            lines.append("学院：\(app.profile.college)，专业：\(app.profile.major)，班级：\(app.profile.className)")
        }
        lines.append(String(format: "必修GPA：%.2f，均分：%.1f，学位绩点：%.2f，挂科：%d门", app.stats.gpa, app.stats.weightedAvg, app.stats.degree.gpa, app.stats.failedCount))
        let cells = app.effectiveCells(week: app.currentWeek).filter { !$0.isMovedOut && !$0.isCancelled }.sorted { ($0.day, $0.sectionIndex) < ($1.day, $1.sectionIndex) }
        if !cells.isEmpty {
            let summary = cells.prefix(16).map { "周\($0.day)第\($0.sectionIndex)节:\($0.courseName)@\($0.location)" }.joined(separator: "；")
            lines.append("本周课表：\(summary)")
        }
        if !app.upcomingExams.isEmpty {
            let examSummary = app.upcomingExams.prefix(8).map { "\($0.courseName) \($0.time) \($0.location)" }.joined(separator: "；")
            lines.append("待考：\(examSummary)")
        }
        return lines.joined(separator: "\n")
    }

    private func requestOpenAICompatible(userText: String, context: String) async throws -> String {
        guard let url = URL(string: app.aiSettings.baseUrl.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            throw AcademicError.message("接口地址无效")
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 30
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Bearer \(app.aiApiKey.trimmingCharacters(in: .whitespacesAndNewlines))", forHTTPHeaderField: "Authorization")

        let systemPrompt = "你是 BetterHRBUST 教务助手，请用简洁清晰的中文回答学生问题。以下为学生本机缓存的教务摘要（不要编造未提供的数据）：\n\(context)"
        var payloadMessages: [[String: String]] = [["role": "system", "content": systemPrompt]]
        for msg in app.aiMessages.suffix(10) where !msg.isError && !msg.text.isEmpty {
            payloadMessages.append(["role": msg.role == "user" ? "user" : "assistant", "content": msg.text])
        }
        if payloadMessages.last?["content"] != userText {
            payloadMessages.append(["role": "user", "content": userText])
        }

        let body: [String: Any] = [
            "model": app.aiSettings.model.ifEmpty(AISettings.defaultModel),
            "messages": payloadMessages,
            "temperature": 0.4
        ]
        req.httpBody = try JSONSerialization.data(withJSONObject: body)

        let (data, response) = try await URLSession.shared.data(for: req)
        guard let http = response as? HTTPURLResponse else { throw AcademicError.message("网络响应异常") }
        guard (200...299).contains(http.statusCode) else {
            let errText = String(data: data, encoding: .utf8) ?? "HTTP \(http.statusCode)"
            throw AcademicError.message("接口错误（\(http.statusCode)）：\(errText.prefix(120))")
        }
        guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let choices = json["choices"] as? [[String: Any]],
              let message = choices.first?["message"] as? [String: Any],
              let content = message["content"] as? String else {
            throw AcademicError.message("接口未返回有效回复")
        }
        return content
    }

    private func saveCurrentSession() {
        let valid = app.aiMessages.filter { !$0.isError && !$0.text.isEmpty }
        guard !valid.isEmpty else { return }
        let title = String((valid.first(where: { $0.role == "user" })?.text ?? "新对话").prefix(18))
        let sessionId = app.activeAISessionId ?? UUID().uuidString
        app.activeAISessionId = sessionId
        let updated = AIChatSession(id: sessionId, title: title, updatedAt: Date(), messages: valid)
        if let idx = app.aiSessions.firstIndex(where: { $0.id == sessionId }) {
            app.aiSessions[idx] = updated
        } else {
            app.aiSessions.insert(updated, at: 0)
        }
        app.aiSessions.sort { $0.updatedAt > $1.updatedAt }
        app.persistAISessions()
    }
}

struct AIHistorySheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    var onSelect: (AIChatSession) -> Void
    var onNewChat: () -> Void
    @State private var deleting: AIChatSession?

    private static let formatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "M/d HH:mm"
        return f
    }()

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text("仅保存已成功回复的对话，按当前账号隔离保存在本机。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                if app.aiSessions.isEmpty {
                    ContentUnavailableView("暂无历史对话记录", systemImage: "bubble.left.and.bubble.right")
                } else {
                    Section {
                        ForEach(app.aiSessions) { session in
                            Button {
                                onSelect(session)
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    HStack {
                                        Text(session.title)
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(.primary)
                                            .lineLimit(1)
                                        Spacer()
                                        if session.id == app.activeAISessionId {
                                            StatusPill(text: "当前", color: AppTheme.brand)
                                        }
                                    }
                                    Text(session.preview)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                    Text("\(session.turnCount) 轮对话 · \(Self.formatter.string(from: session.updatedAt))")
                                        .font(.caption2)
                                        .foregroundStyle(.tertiary)
                                }
                                .padding(.vertical, 2)
                            }
                            .swipeActions(edge: .trailing) {
                                Button(role: .destructive) {
                                    deleting = session
                                } label: {
                                    Label("删除", systemImage: "trash")
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("历史对话")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("新对话", action: onNewChat)
                }
            }
            .alert("删除这条对话？", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } })) {
                Button("删除", role: .destructive) {
                    if let target = deleting {
                        app.aiSessions.removeAll { $0.id == target.id }
                        if app.activeAISessionId == target.id {
                            app.activeAISessionId = nil
                            app.aiMessages = []
                        }
                        app.persistAISessions()
                    }
                    deleting = nil
                }
                Button("取消", role: .cancel) { deleting = nil }
            } message: {
                Text("删除后无法恢复。")
            }
        }
        .adaptiveSheetSizing(.form)
    }
}

struct AISettingsSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss

    @State private var apiKey = ""
    @State private var baseUrl = AISettings.defaultBaseUrl
    @State private var model = AISettings.defaultModel
    @State private var allowProfileAccess = true
    @State private var autoFillCaptcha = false
    @State private var testing = false
    @State private var testStatus = ""
    @State private var testSucceeded = false
    @State private var showCustomUrl = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack(spacing: 12) {
                        IconTile(systemImage: "sparkles", tint: AppTheme.brand, size: 42)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("AI 模型设置")
                                .font(.headline)
                            Text(app.aiKeyConfigured ? "已安全保存 API Key（Keychain）" : "未配置密钥 · 填写后开启在线对话")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                Section("API 密钥") {
                    SecureField(app.aiKeyConfigured ? "留空保持现有密钥不变" : "DeepSeek API Key（sk-...）", text: $apiKey)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    if app.aiKeyConfigured {
                        Button("清除已保存密钥", role: .destructive) {
                            app.aiApiKey = ""
                            apiKey = ""
                            app.saveAISettings()
                        }
                    }
                }

                Section("隐私与辅助") {
                    Toggle("允许查询脱敏学籍", isOn: $allowProfileAccess)
                    Text("仅开放学院、专业与班级（用于核对通知班级），证件号/手机号/邮箱始终不会发送。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Toggle("登录页尝试 AI 自动识别验证码", isOn: $autoFillCaptcha)
                }

                Section {
                    DisclosureGroup("自定义兼容接口地址", isExpanded: $showCustomUrl) {
                        TextField("https://api.deepseek.com/chat/completions", text: $baseUrl)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        TextField("模型名称", text: $model)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                }

                Section {
                    Button {
                        Task { await testConnection() }
                    } label: {
                        HStack {
                            Text(testing ? "正在测试连接…" : "测试连接")
                            Spacer()
                            if testing { ProgressView().controlSize(.small) }
                        }
                    }
                    .disabled(testing)
                    if !testStatus.isEmpty {
                        Label(testStatus, systemImage: testSucceeded ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                            .font(.caption)
                            .foregroundStyle(testSucceeded ? AppTheme.emerald : .red)
                    }
                }
            }
            .navigationTitle("AI 模型设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") {
                        let trimmedKey = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !trimmedKey.isEmpty {
                            app.aiApiKey = trimmedKey
                        }
                        app.aiSettings.baseUrl = baseUrl.trimmingCharacters(in: .whitespacesAndNewlines).ifEmpty(AISettings.defaultBaseUrl)
                        app.aiSettings.model = model.trimmingCharacters(in: .whitespacesAndNewlines).ifEmpty(AISettings.defaultModel)
                        app.aiSettings.allowProfileAccess = allowProfileAccess
                        app.aiSettings.autoFillCaptcha = autoFillCaptcha
                        app.saveAISettings()
                        dismiss()
                    }
                }
            }
            .onAppear {
                baseUrl = app.aiSettings.baseUrl
                model = app.aiSettings.model
                allowProfileAccess = app.aiSettings.allowProfileAccess
                autoFillCaptcha = app.aiSettings.autoFillCaptcha
                showCustomUrl = !app.aiSettings.isDeepSeekOfficial
            }
        }
        .adaptiveSheetSizing(.form)
    }

    private func testConnection() async {
        let keyToUse = apiKey.trimmingCharacters(in: .whitespacesAndNewlines).ifEmpty(app.aiApiKey.trimmingCharacters(in: .whitespacesAndNewlines))
        guard !keyToUse.isEmpty else {
            testSucceeded = false
            testStatus = "请先填写 API Key"
            return
        }
        guard let url = URL(string: baseUrl.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            testSucceeded = false
            testStatus = "接口地址无效"
            return
        }
        testing = true
        testStatus = ""
        defer { testing = false }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 15
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Bearer \(keyToUse)", forHTTPHeaderField: "Authorization")
        let body: [String: Any] = [
            "model": model.ifEmpty(AISettings.defaultModel),
            "messages": [["role": "user", "content": "Reply OK."]],
            "max_tokens": 16
        ]
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        do {
            let (data, response) = try await URLSession.shared.data(for: req)
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            if (200...299).contains(code),
               let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
               let choices = json["choices"] as? [[String: Any]], !choices.isEmpty {
                testSucceeded = true
                testStatus = "连接成功"
            } else {
                testSucceeded = false
                testStatus = "连接失败（HTTP \(code)），请检查地址与密钥"
            }
        } catch {
            testSucceeded = false
            testStatus = "连接失败：\(error.localizedDescription)"
        }
    }
}
