import PhotosUI
import SwiftUI
import UIKit

struct AIAssistantView: View {
    @ObservedObject var conversation: AssistantConversation
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    var showsCloseButton: Bool = true

    @State private var input = ""
    @State private var responseID: UUID?
    @State private var followAnswer = true
    private var isResponding: Bool { responseID != nil }
    @State private var activeTask: Task<Void, Never>?
    @State private var showSettings = false
    @State private var showHistory = false
    @State private var showHistoryPane = true
    @State private var showPhotoPicker = false
    @State private var pickerItem: PhotosPickerItem?
    @State private var pendingImage: UIImage?
    @State private var messageImages: [UUID: UIImage] = [:]
    @State private var showVoiceHint = false

    private var suggestions: [(title: String, subtitle: String, icon: String, tint: Color, prompt: String, action: String)] {
        [
            (L10n.t("学业进度", "Academic Progress"), L10n.t("查 GPA、学位绩点和已修学分", "Check GPA, Degree GPA & earned credits"), "graduationcap.fill", AppTheme.brand, L10n.t("帮我查一下现在的必修课 GPA、学位绩点和学分完成进度", "Check my current required GPA, Degree GPA, and credit progress."), "prompt"),
            (L10n.t("今明课表", "Today & Tomorrow"), L10n.t("几点上课？在哪间教室？", "Times and rooms for upcoming classes"), "calendar", .teal, L10n.t("今天和明天都有什么课？几点在哪个教室？", "What classes do I have today and tomorrow, and in which rooms?"), "prompt"),
            (L10n.t("近期考试", "Upcoming Exams"), L10n.t("查考试时间和考场", "Check exam dates and locations"), "list.clipboard.fill", .orange, L10n.t("帮我查一下最近有哪些考试安排、时间和考场", "Show my upcoming exam schedule, times, and locations."), "prompt"),
            (L10n.t("一句话加课", "Quick Add Class"), L10n.t("本周四下午 1:30 加一节算法课", "Add an Algorithms class Thu 13:30"), "calendar.badge.plus", .purple, L10n.t("帮我在本周周四下午1点半的时候加一节算法课", "Add an Algorithms class this Thursday at 13:30."), "prompt"),
            (L10n.t("识别截图", "Scan Screenshot"), L10n.t("从通知中提取调课、补课信息", "Extract schedule changes from a notice"), "photo", .blue, "", "image"),
            (L10n.t("语音提问", "Voice Input"), L10n.t("使用键盘听写或文字输入", "Use keyboard dictation or typing"), "mic.fill", .pink, "", "voice")
        ]
    }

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
                        Button(L10n.t("关闭", "Close")) { dismiss() }
                    }
                }
                ToolbarItemGroup(placement: .topBarTrailing) {
                    if !conversation.messages.isEmpty {
                        Button {
                            startNewChat()
                        } label: {
                            Image(systemName: "square.and.pencil")
                        }
                        .accessibilityLabel(L10n.t("新建对话", "New Chat"))
                    }
                    Button {
                        if canShowInlineHistory {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                showHistoryPane.toggle()
                            }
                        } else {
                            stopResponse()
                            showHistory = true
                        }
                    } label: {
                        Image(systemName: canShowInlineHistory ? "sidebar.left" : "clock.arrow.circlepath")
                    }
                    .accessibilityLabel(canShowInlineHistory ? L10n.t("切换历史会话栏", "Toggle History Sidebar") : L10n.t("历史记录", "Chat History"))
                    Button {
                        showSettings = true
                    } label: {
                        Image(systemName: "slider.horizontal.3")
                    }
                    .accessibilityLabel(L10n.t("AI 模型设置", "AI Model Settings"))
                }
            }
        }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(L10n.t("AI 教务助手", "AI Assistant"))
        .navigationBarTitleDisplayMode(.inline)
        .photosPicker(isPresented: $showPhotoPicker, selection: $pickerItem, matching: .images)
        .onDisappear { stopResponse() }
        .onChange(of: app.aiKeyConfigured) { _, configured in
            if !configured { stopResponse() }
        }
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
                selectSession(session)
                showHistory = false
            }, onNewChat: {
                startNewChat()
                showHistory = false
            })
        }
        .alert(L10n.t("语音输入提示", "Voice Input Tip"), isPresented: $showVoiceHint) {
            Button(L10n.t("知道了", "Got It"), role: .cancel) {}
        } message: {
            Text(L10n.t("可直接点击下方输入框右侧系统键盘的麦克风按钮进行语音听写。", "Tap the microphone key on the system keyboard to dictate your question."))
        }
    }

    private var chatCanvas: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 14) {
                    if conversation.messages.isEmpty {
                        emptyState
                    } else {
                        ForEach(conversation.messages) { msg in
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
            .onScrollGeometryChange(for: Bool.self) { geometry in
                geometry.contentSize.height - geometry.visibleRect.maxY < 90
            } action: { _, nearBottom in
                followAnswer = nearBottom
            }
            .onChange(of: conversation.messages.last?.text) { _, _ in
                if followAnswer && isResponding { proxy.scrollTo("bottom-anchor", anchor: .bottom) }
            }
            .onChange(of: conversation.messages.count) { _, _ in
                followAnswer = true
                withAnimation(.easeOut(duration: 0.2)) {
                    proxy.scrollTo("bottom-anchor", anchor: .bottom)
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if app.aiKeyConfigured { composerDock }
        }
    }

    private var inlineHistoryPane: some View {
        VStack(spacing: 0) {
            HStack {
                Text(L10n.t("历史对话", "Chat History"))
                    .font(.headline)
                Spacer()
                Button {
                    startNewChat()
                } label: {
                    Label(L10n.t("新对话", "New Chat"), systemImage: "plus")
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
                    L10n.t("暂无历史记录", "No History Yet"),
                    systemImage: "bubble.left.and.bubble.right",
                    description: Text(L10n.t("已成功回复的对话会自动保存在本机", "Completed chats are saved automatically on this device"))
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView {
                    LazyVStack(spacing: 8) {
                        ForEach(app.aiSessions) { session in
                            let isCurrent = session.id == app.activeAISessionId
                            Button {
                                selectSession(session)
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    HStack {
                                        Text(session.title)
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(.primary)
                                            .lineLimit(1)
                                        Spacer()
                                        if isCurrent {
                                            StatusPill(text: L10n.t("当前", "Active"), color: AppTheme.brand)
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
                                    if app.activeAISessionId == session.id { stopResponse() }
                                    app.aiSessions.removeAll { $0.id == session.id }
                                    if app.activeAISessionId == session.id {
                                        app.activeAISessionId = nil
                                        conversation.messages = []
                                    }
                                    app.persistAISessions()
                                } label: {
                                    Label(L10n.t("删除对话", "Delete Chat"), systemImage: "trash")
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
                Image("Assistant")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 64, height: 64)
                Text("BetterHRBUST AI")
                    .font(.title2.bold())
                #if DEBUG
                Text(app.isDemoMode ? L10n.t("演示模式下提供本地智能回复；配置 DeepSeek Key 后支持在线对话。", "Local demo replies active. Add a DeepSeek API Key to chat online.") : L10n.t("基于本地教务缓存回答课表、成绩、考试与学习规划问题。", "Ask about your schedule, grades, exams, and study plans using your Offline Cache."))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                #else
                Text(L10n.t("基于本地教务缓存回答课表、成绩、考试与学习规划问题。", "Ask about your schedule, grades, exams, and study plans using your Offline Cache."))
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
                                Text(L10n.t("配置 DeepSeek API Key", "Configure DeepSeek API Key"))
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.primary)
                                Text(L10n.t("密钥仅保存在本机 Keychain", "Stored securely in your local Keychain"))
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
        guard app.aiKeyConfigured || app.isDemoMode else { showSettings = true; return }
        switch item.action {
        case "image":
            showPhotoPicker = true
        case "voice":
            showVoiceHint = true
        default:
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
                        Label(L10n.t("已附带一张图片", "Image attached"), systemImage: "photo")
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
                    Button(L10n.t("去设置", "Settings")) { showSettings = true }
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
                        Text(L10n.t("正在思考并整理回复…", "Thinking…"))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                } else {
                    AssistantMarkdown(source: msg.text)
                        .font(.body)
                        .textSelection(.enabled)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.horizontal, 4)
        }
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
                        Text(L10n.t("已选图片（将随消息发送）", "Image attached"))
                            .font(.caption.weight(.semibold))
                        Text(L10n.t("可补充说明，或直接点击发送", "Add a note or tap Send"))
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
                .accessibilityLabel(L10n.t("选择图片", "Attach Image"))

                TextField(L10n.t("问 GPA、查课、调课，或发截图…", "Ask about GPA, classes, exams, or attach an image…"), text: $input, axis: .vertical)
                    .lineLimit(1...5)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 20, style: .continuous))

                if isResponding {
                    Button {
                        stopResponse()
                    } label: {
                        Image(systemName: "stop.fill")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(width: 36, height: 36)
                            .background(Color.red, in: Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(L10n.t("停止生成", "Stop"))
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
                    .accessibilityLabel(L10n.t("发送", "Send"))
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

    private func stopResponse() {
        guard let id = responseID else { return }
        activeTask?.cancel()
        activeTask = nil
        responseID = nil
        guard let index = conversation.messages.firstIndex(where: { $0.id == id }) else { return }
        if conversation.messages[index].text.isEmpty {
            conversation.messages.remove(at: index)
        } else {
            conversation.messages[index].toolTraces = [AIToolTrace(label: L10n.t("已停止生成", "Stopped"))]
        }
        saveCurrentSession()
    }

    private func selectSession(_ session: AIChatSession) {
        stopResponse()
        app.activeAISessionId = session.id
        conversation.messages = app.aiSessions.first(where: { $0.id == session.id })?.messages ?? session.messages
    }

    private func startNewChat() {
        stopResponse()
        app.activeAISessionId = nil
        conversation.messages = []
        pendingImage = nil
    }

    private func send(text rawText: String) {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        let image = pendingImage
        guard !isResponding, !trimmed.isEmpty || image != nil else { return }
        let userText = trimmed.isEmpty ? L10n.t("请帮我识别这张图片的内容", "Please identify the content in this image") : trimmed
        input = ""
        pendingImage = nil

        let userMsg = AIMessage(role: "user", text: userText, hadImage: image != nil)
        if let image { messageImages[userMsg.id] = image }
        conversation.messages.append(userMsg)

        let id = UUID()
        responseID = id
        activeTask = Task { @MainActor in
            guard !Task.isCancelled, responseID == id else { return }
            guard conversation.messages.last?.id == userMsg.id else {
                responseID = nil
                activeTask = nil
                return
            }
            await respond(to: userText, hasImage: image != nil, placeholderId: id)
            guard responseID == id else { return }
            responseID = nil
            activeTask = nil
            if conversation.messages.contains(where: { $0.id == userMsg.id }) { saveCurrentSession() }
        }
    }

    private func respond(to text: String, hasImage: Bool, placeholderId: UUID) async {
        if app.isDemoMode || !app.aiKeyConfigured {
            let reply = buildLocalReply(for: text, hasImage: hasImage)
            let trace = AIToolTrace(label: L10n.t("查询本地教务数据", "Querying Offline Cache"), summary: L10n.t("已完成", "Done"), isRunning: false, isError: false)
            conversation.messages.append(AIMessage(role: "assistant", text: reply, toolTraces: [trace]))
            return
        }

        let runningTrace = AIToolTrace(label: L10n.t("整理本地教务上下文", "Preparing academic context"), summary: "", isRunning: true, isError: false)
        conversation.messages.append(AIMessage(id: placeholderId, role: "assistant", text: "", toolTraces: [runningTrace]))

        let context = buildContextSummary()
        do {
            let reply = try await requestOpenAICompatible(userText: text, context: context) { partial in
                guard responseID == placeholderId, conversation.messages.last?.id == placeholderId else { return }
                let index = conversation.messages.count - 1
                if conversation.messages[index].text.isEmpty { conversation.messages[index].toolTraces = [] }
                conversation.messages[index].text = partial
            }
            guard !Task.isCancelled, responseID == placeholderId,
                  let index = conversation.messages.firstIndex(where: { $0.id == placeholderId }) else { return }
            conversation.messages[index].text = reply
            conversation.messages[index].toolTraces = []
        } catch {
            guard !Task.isCancelled, responseID == placeholderId,
                  let idx = conversation.messages.firstIndex(where: { $0.id == placeholderId }) else { return }
            if !conversation.messages[idx].text.isEmpty {
                conversation.messages[idx].toolTraces = [AIToolTrace(label: L10n.t("连接中断，已保留部分回复", "Interrupted. Partial reply saved."), isError: true)]
            } else {
                let reason = error is AssistantReply.Failure ? L10n.t("接口未返回有效回复", "No valid response returned") : error.localizedDescription
                conversation.messages[idx] = AIMessage(role: "assistant", text: L10n.isEnglish ? "Request failed: \(reason)" : "请求失败：\(reason)", isError: true)
            }
        }
    }

    private func prefersEnglishReply(for text: String) -> Bool {
        let cjkCount = text.unicodeScalars.filter { (0x4E00...0x9FFF).contains($0.value) }.count
        let latinWords = text.split { !$0.isLetter }.filter { token in
            token.unicodeScalars.allSatisfy { (0x41...0x5A).contains($0.value) || (0x61...0x7A).contains($0.value) }
        }.count
        if cjkCount > 0 && cjkCount >= latinWords { return false }
        if latinWords > cjkCount { return true }
        return L10n.isEnglish
    }

    private func buildLocalReply(for text: String, hasImage: Bool) -> String {
        let en = prefersEnglishReply(for: text)
        if hasImage {
            return en
                ? "Image received. To analyze screenshots, add a DeepSeek API Key (vision model) in Settings, or add/reschedule classes manually."
                : "已收到图片。如需真实识别通知截图，请在右上角「设置」中填写 DeepSeek API Key（支持视觉模型），或在课表页直接添加/调整课程。"
        }
        let lower = text.lowercased()
        if text.contains("成绩") || text.contains("GPA") || lower.contains("gpa") || text.contains("绩点") || text.contains("学分") || lower.contains("grade") || lower.contains("credit") || lower.contains("score") {
            let s = app.stats
            let reqGpaText = s.gpaAvailable ? String(format: "%.2f / 5.0", s.gpa) : (en ? "Not available yet" : "暂无已出成绩")
            let avgText = s.gpaAvailable ? String(format: "%.1f", s.weightedAvg) : "—"
            let degreeText: String = {
                if s.degree.gpaAvailable {
                    return String(format: en ? "%.2f (%@)" : "%.2f（%@）", s.degree.gpa, s.degree.qualified ? (en ? "Met" : "达标") : (en ? "Not Met" : "未达标"))
                }
                return en ? "Not available yet" : "暂无已出成绩"
            }()
            if en {
                return "**Academic Overview (Offline Cache)**\n\n- Required GPA: **\(reqGpaText)**\n- Weighted Average: **\(avgText)**\n- Credits: **\(formatCleanNumber(app.credits.earnedTotal)) / \(formatCleanNumber(app.credits.requiredTotal))**\n- Degree GPA: **\(degreeText)**\n- Failed Courses: **\(s.failedCount)**"
            }
            return "**学业概览（本地缓存）**\n\n- 必修课 GPA：**\(reqGpaText)**\n- 加权均分：**\(avgText)**\n- 已获学分：**\(formatCleanNumber(app.credits.earnedTotal)) / \(formatCleanNumber(app.credits.requiredTotal))**\n- 学位绩点：**\(degreeText)**\n- 挂科门数：**\(s.failedCount) 门**"
        }
        if text.contains("考试") || text.contains("考场") || lower.contains("exam") {
            let upcoming = app.upcomingExams
            if upcoming.isEmpty {
                return en
                    ? "No upcoming exams. Check Academics → Exams → All Exams for completed records."
                    : "目前没有待考安排，可以在「学业 → 考试日程 → 全部考试」查看历史考试。"
            }
            let lines = upcoming.prefix(5).map {
                en
                    ? "- **\($0.courseName)**: \($0.time) · \($0.location) (in \($0.countdownDays)d)"
                    : "- **\($0.courseName)**：\($0.time) · \($0.location)（\($0.countdownDays) 天后）"
            }
            return (en ? "**Upcoming Exams (\(upcoming.count))**\n\n" : "**近期考试安排（共 \(upcoming.count) 门）**\n\n") + lines.joined(separator: "\n")
        }
        if text.contains("课") || text.contains("今天") || text.contains("明天") || lower.contains("class") || lower.contains("schedule") || lower.contains("today") || lower.contains("tomorrow") {
            let today = TimetableLogic.todayDayOfWeek()
            let tomorrow = today == 7 ? 1 : today + 1
            let todayCells = app.effectiveCells(week: app.currentWeek).filter { $0.day == today && !$0.isMovedOut && !$0.isCancelled }.sorted { $0.sectionIndex < $1.sectionIndex }
            let tomorrowCells = app.effectiveCells(week: app.currentWeek).filter { $0.day == tomorrow && !$0.isMovedOut && !$0.isCancelled }.sorted { $0.sectionIndex < $1.sectionIndex }
            let todayText = todayCells.isEmpty
                ? (en ? "No classes today" : "今日无课")
                : todayCells.map { "- \(en ? "Block \($0.sectionIndex)" : "第\($0.sectionIndex)大节") **\($0.courseName)** (\($0.location))" }.joined(separator: "\n")
            let tomorrowText = tomorrowCells.isEmpty
                ? (en ? "No classes tomorrow" : "明日无课")
                : tomorrowCells.map { "- \(en ? "Block \($0.sectionIndex)" : "第\($0.sectionIndex)大节") **\($0.courseName)** (\($0.location))" }.joined(separator: "\n")
            return en
                ? "**Week \(app.currentWeek) Schedule**\n\n**Today**\n\(todayText)\n\n**Tomorrow**\n\(tomorrowText)"
                : "**第 \(app.currentWeek) 周课表摘要**\n\n**今天**\n\(todayText)\n\n**明天**\n\(tomorrowText)"
        }
        #if DEBUG
        if app.isDemoMode {
            return en
                ? "Received your question. Demo mode does not call external AI APIs; add a DeepSeek API Key in Settings to enable live chat."
                : "已收到你的问题。当前为演示模式，不会调用外部 AI 服务；在右上角「设置」填入 DeepSeek API Key 后，即可启用真实在线对话。"
        }
        #endif
        return en
            ? "No API Key configured. Open Settings in the top-right corner to add a DeepSeek API Key."
            : "尚未配置 API Key，请点击右上角「设置」填写 DeepSeek API Key。"
    }

    private func buildContextSummary() -> String {
        let s = app.stats
        let gpaSummary: String = {
            if L10n.isEnglish {
                let req = s.gpaAvailable ? String(format: "%.2f", s.gpa) : "N/A"
                let avg = s.gpaAvailable ? String(format: "%.1f", s.weightedAvg) : "N/A"
                let deg = s.degree.gpaAvailable ? String(format: "%.2f", s.degree.gpa) : "N/A"
                return "Required GPA: \(req), Weighted Avg: \(avg), Degree GPA: \(deg), Failed: \(s.failedCount)"
            }
            let req = s.gpaAvailable ? String(format: "%.2f", s.gpa) : "暂无"
            let avg = s.gpaAvailable ? String(format: "%.1f", s.weightedAvg) : "暂无"
            let deg = s.degree.gpaAvailable ? String(format: "%.2f", s.degree.gpa) : "暂无"
            return "必修GPA：\(req)，均分：\(avg)，学位绩点：\(deg)，挂科：\(s.failedCount)门"
        }()
        var lines: [String] = []
        lines.append(L10n.isEnglish
            ? "Current Teaching Week: Week \(app.currentWeek) of \(app.semesterTotalWeeks)"
            : "当前教学周：第 \(app.currentWeek) 周（共 \(app.semesterTotalWeeks) 周）")
        if app.aiSettings.allowProfileAccess {
            lines.append(L10n.isEnglish
                ? "College: \(app.profile.college), Major: \(app.profile.major), Class: \(app.profile.className)"
                : "学院：\(app.profile.college)，专业：\(app.profile.major)，班级：\(app.profile.className)")
        }
        lines.append(gpaSummary)
        let cells = app.effectiveCells(week: app.currentWeek).filter { !$0.isMovedOut && !$0.isCancelled }.sorted { ($0.day, $0.sectionIndex) < ($1.day, $1.sectionIndex) }
        if !cells.isEmpty {
            let summary = cells.prefix(16).map {
                L10n.isEnglish
                    ? "\(L10n.weekdayShort($0.day)) Block \($0.sectionIndex): \($0.courseName) @ \($0.location)"
                    : "周\($0.day)第\($0.sectionIndex)节:\($0.courseName)@\($0.location)"
            }.joined(separator: L10n.isEnglish ? "; " : "；")
            lines.append(L10n.isEnglish ? "This Week's Schedule: \(summary)" : "本周课表：\(summary)")
        }
        if !app.upcomingExams.isEmpty {
            let examSummary = app.upcomingExams.prefix(8).map { "\($0.courseName) \($0.time) \($0.location)" }.joined(separator: L10n.isEnglish ? "; " : "；")
            lines.append(L10n.isEnglish ? "Upcoming Exams: \(examSummary)" : "待考：\(examSummary)")
        }
        return lines.joined(separator: "\n")
    }

    private func requestOpenAICompatible(userText: String, context: String, onUpdate: (String) -> Void) async throws -> String {
        guard let url = URL(string: app.aiSettings.baseUrl.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            throw AcademicError.message(L10n.t("接口地址无效", "Invalid API endpoint URL"))
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 90
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Bearer \(app.aiApiKey.trimmingCharacters(in: .whitespacesAndNewlines))", forHTTPHeaderField: "Authorization")

        let systemPrompt = L10n.isEnglish
            ? "You are the BetterHRBUST academic assistant. Give concise, accurate answers based on the student's local cached data (never fabricate missing values). \(L10n.aiDefaultLanguageInstruction)\n\(context)"
            : "你是 BetterHRBUST 教务助手，请用简洁清晰的语言回答学生问题。\(L10n.aiDefaultLanguageInstruction) 以下为学生本机缓存的教务摘要（不要编造未提供的数据）：\n\(context)"
        var payloadMessages: [[String: String]] = [["role": "system", "content": systemPrompt]]
        for msg in conversation.messages.suffix(10) where !msg.isError && !msg.text.isEmpty {
            payloadMessages.append(["role": msg.role == "user" ? "user" : "assistant", "content": msg.text])
        }
        if payloadMessages.last?["content"] != userText {
            payloadMessages.append(["role": "user", "content": userText])
        }

        let body: [String: Any] = [
            "model": app.aiSettings.model.ifEmpty(AISettings.defaultModel),
            "messages": payloadMessages,
            "stream": true,
            "temperature": 0.4
        ]
        req.httpBody = try JSONSerialization.data(withJSONObject: body)

        req.setValue("text/event-stream, application/json", forHTTPHeaderField: "Accept")
        let (bytes, response) = try await URLSession.shared.bytes(for: req)
        guard let http = response as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        guard (200...299).contains(http.statusCode) else {
            throw AcademicError.message("HTTP \(http.statusCode)")
        }

        var reply = AssistantReply()
        var lastUpdate = Date.distantPast
        var lastCount = 0
        do {
            for try await line in bytes.lines {
                try Task.checkCancellation()
                try reply.consume(line)
                let now = Date()
                let count = reply.text.utf8.count
                if count != lastCount && (reply.done || now.timeIntervalSince(lastUpdate) >= 0.06) {
                    onUpdate(reply.text)
                    lastUpdate = now
                    lastCount = count
                }
                if reply.done { break }
            }
        } catch {
            if !Task.isCancelled && !reply.text.isEmpty { onUpdate(reply.text) }
            throw error
        }
        if !reply.done && !reply.text.isEmpty { onUpdate(reply.text) }
        try Task.checkCancellation()
        return try reply.finish()
    }

    private func saveCurrentSession() {
        let valid = conversation.messages.filter { !$0.isError && !$0.text.isEmpty }
        guard !valid.isEmpty else { return }
        let title = String((valid.first(where: { $0.role == "user" })?.text ?? L10n.t("新对话", "New Chat")).prefix(18))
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
                    Text(L10n.t("仅保存已成功回复的对话，按当前账号隔离保存在本机。", "Only completed chats are saved locally per account."))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                if app.aiSessions.isEmpty {
                    ContentUnavailableView(L10n.t("暂无历史对话记录", "No History Yet"), systemImage: "bubble.left.and.bubble.right")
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
                                            StatusPill(text: L10n.t("当前", "Active"), color: AppTheme.brand)
                                        }
                                    }
                                    Text(session.preview)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                    Text(L10n.isEnglish ? "\(session.turnCount) turns · \(Self.formatter.string(from: session.updatedAt))" : "\(session.turnCount) 轮对话 · \(Self.formatter.string(from: session.updatedAt))")
                                        .font(.caption2)
                                        .foregroundStyle(.tertiary)
                                }
                                .padding(.vertical, 2)
                            }
                            .swipeActions(edge: .trailing) {
                                Button(role: .destructive) {
                                    deleting = session
                                } label: {
                                    Label(L10n.t("删除", "Delete"), systemImage: "trash")
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle(L10n.t("历史对话", "Chat History"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.t("关闭", "Close")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("新对话", "New Chat"), action: onNewChat)
                }
            }
            .alert(L10n.t("删除这条对话？", "Delete this chat?"), isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } })) {
                Button(L10n.t("删除", "Delete"), role: .destructive) {
                    if let target = deleting {
                        app.aiSessions.removeAll { $0.id == target.id }
                        if app.activeAISessionId == target.id {
                            app.activeAISessionId = nil
                            app.conversation.messages = []
                        }
                        app.persistAISessions()
                    }
                    deleting = nil
                }
                Button(L10n.t("取消", "Cancel"), role: .cancel) { deleting = nil }
            } message: {
                Text(L10n.t("删除后无法恢复。", "This cannot be undone."))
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
                            Text(L10n.t("AI 模型设置", "AI Model Settings"))
                                .font(.headline)
                            Text(app.aiKeyConfigured ? L10n.t("已安全保存 API Key（Keychain）", "API Key saved securely in Keychain") : L10n.t("未配置密钥 · 填写后开启在线对话", "No API Key · Add one to chat online"))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                Section(L10n.t("API 密钥", "API Key")) {
                    SecureField(app.aiKeyConfigured ? L10n.t("留空保持现有密钥不变", "Leave blank to keep existing key") : "DeepSeek API Key (sk-...)", text: $apiKey)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    if app.aiKeyConfigured {
                        Button(L10n.t("清除已保存密钥", "Remove Saved Key"), role: .destructive) {
                            app.aiApiKey = ""
                            apiKey = ""
                            app.saveAISettings()
                        }
                    }
                }

                Section(L10n.t("隐私与辅助", "Privacy & Helpers")) {
                    Toggle(L10n.t("允许查询脱敏学籍", "Allow Masked Enrollment Access"), isOn: $allowProfileAccess)
                        .tint(AppTheme.switchTint)
                    Text(L10n.t("仅开放学院、专业与班级（用于核对通知班级），证件号/手机号/邮箱始终不会发送。", "Shares only college, major, and class. ID, phone, and email are never sent."))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Toggle(L10n.t("登录页尝试 AI 自动识别验证码", "Try AI captcha recognition on sign-in"), isOn: $autoFillCaptcha)
                        .tint(AppTheme.switchTint)
                }

                Section {
                    DisclosureGroup(L10n.t("自定义兼容接口地址", "Custom OpenAI-Compatible Endpoint"), isExpanded: $showCustomUrl) {
                        TextField("https://api.deepseek.com/chat/completions", text: $baseUrl)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        TextField(L10n.t("模型名称", "Model Name"), text: $model)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                }

                Section {
                    Button {
                        Task { await testConnection() }
                    } label: {
                        HStack {
                            Text(testing ? L10n.t("正在测试连接…", "Testing connection…") : L10n.t("测试连接", "Test Connection"))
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
            .navigationTitle(L10n.t("AI 模型设置", "AI Model Settings"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.t("取消", "Cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("保存", "Save")) {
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
            testStatus = L10n.t("请先填写 API Key", "Please enter an API Key first")
            return
        }
        guard let url = URL(string: baseUrl.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            testSucceeded = false
            testStatus = L10n.t("接口地址无效", "Invalid API endpoint URL")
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
                testStatus = L10n.t("连接成功", "Connection successful")
            } else {
                testSucceeded = false
                testStatus = L10n.isEnglish ? "Connection failed (HTTP \(code)). Check URL and API Key." : "连接失败（HTTP \(code)），请检查地址与密钥"
            }
        } catch {
            testSucceeded = false
            testStatus = L10n.isEnglish ? "Connection failed: \(error.localizedDescription)" : "连接失败：\(error.localizedDescription)"
        }
    }
}

private struct AssistantMarkdown: View {
    let source: String

    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            ForEach(Array(AssistantBlock.parse(source).enumerated()), id: \.offset) { _, block in
                blockView(block)
            }
        }
        .foregroundStyle(.primary)
    }

    private func inline(_ raw: String) -> Text {
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        return Text((try? AttributedString(markdown: raw, options: options)) ?? AttributedString(raw))
    }

    @ViewBuilder private func blockView(_ block: AssistantBlock) -> some View {
        switch block {
        case let .heading(level, title):
            inline(title).font(level == 1 ? .title2.bold() : (level == 2 ? .title3.bold() : .headline))
                .padding(.top, 4)
        case let .paragraph(text):
            inline(text).lineSpacing(3)
        case let .item(marker, text):
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(verbatim: marker).foregroundStyle(.secondary)
                inline(text)
            }
        case let .quote(text):
            inline(text)
                .foregroundStyle(.secondary)
                .padding(.leading, 12)
                .overlay(alignment: .leading) { Capsule().fill(.secondary).frame(width: 3) }
        case let .code(language, code):
            VStack(alignment: .leading, spacing: 6) {
                if !language.isEmpty { Text(verbatim: language).font(.caption).foregroundStyle(.secondary) }
                ScrollView(.horizontal) {
                    Text(verbatim: code).font(.system(.callout, design: .monospaced)).fixedSize()
                }
            }
            .padding(12)
            .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12))
        case let .table(rows):
            ScrollView(.horizontal) {
                Grid(alignment: .leading, horizontalSpacing: 16, verticalSpacing: 8) {
                    ForEach(rows.indices, id: \.self) { row in
                        GridRow {
                            ForEach(rows[row].indices, id: \.self) { column in
                                inline(rows[row][column]).font(row == 0 ? .subheadline.bold() : .subheadline)
                            }
                        }
                        if row == 0 { Divider().gridCellUnsizedAxes(.horizontal) }
                    }
                }
                .padding(12)
            }
            .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12))
        case .divider:
            Divider()
        }
    }
}
