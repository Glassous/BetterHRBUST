import PhotosUI
import SwiftUI
import UIKit

struct DashboardView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.colorScheme) private var colorScheme
    @State private var pickerItem: PhotosPickerItem?
    @State private var showPhotoPicker = false
    @State private var showGpaHelp = false
    @State private var selectedNotice: NoticeItem?

    private static let headerDateFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "M月d日  EEEE"
        return formatter
    }()

    var body: some View {
        GeometryReader { geo in
            let targetHeaderHeight = max(460, geo.size.height * 0.60)
            let topSafe = max(geo.safeAreaInsets.top, 44)
            let bannerOffset: CGFloat = (app.isDemoMode ? 44 : 0) + (app.showSessionBanner ? 64 : 0)

            ScrollView {
                VStack(spacing: 14) {
                    heroHeader(targetHeight: targetHeaderHeight, topPadding: topSafe + 16 + bannerOffset)
                    waterfallGrid
                        .padding(.horizontal, 12)
                }
                .padding(.bottom, 124)
            }
            .background(Color(.systemGroupedBackground))
            .ignoresSafeArea(edges: .top)
            .refreshable {
                await app.syncAll(manual: true)
                await app.loadPortal()
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .photosPicker(isPresented: $showPhotoPicker, selection: $pickerItem, matching: .images)
        .onChange(of: pickerItem) { _, item in
            Task {
                if let data = try? await item?.loadTransferable(type: Data.self),
                   let image = UIImage(data: data) {
                    app.setCoverImage(image, seed: averageColor(image))
                }
            }
        }
        .alert("GPA 计算说明", isPresented: $showGpaHelp) {
            Button("知道了", role: .cancel) {}
        } message: {
            Text("首页展示必修课平均学分绩点（5.0 分制）。学位绩点、推免资格自检与学业风险预警可在「学业 → 成绩单 → 特色算法详情」查看。")
        }
        .sheet(item: $selectedNotice) { notice in
            NoticeDetailSheet(notice: notice)
        }
    }

    // MARK: - Large Top Header (60% Screen Height + Scenic Landscape + Holiday Mascots)

    private func heroHeader(targetHeight: CGFloat, topPadding: CGFloat) -> some View {
        let now = Date()
        let festival = FestivalTheme.current(date: now)
        let vacation = festival == nil ? FestivalTheme.vacation(date: now, currentWeek: app.currentWeek, totalWeeks: app.semesterTotalWeeks) : nil
        let plan = TimetableLogic.resolveUpcoming(
            cells: app.timetable.cells,
            overrides: app.overrides,
            currentWeek: app.currentWeek,
            totalWeeks: app.semesterTotalWeeks,
            now: now
        )
        let mascotClearance: CGFloat = {
            guard let plan else { return 118 }
            if plan.entries.count > 2 { return 212 }
            if plan.entries.count > 1 { return 188 }
            return 146
        }()
        let greetingSub = festival?.subtitle.replacingOccurrences(of: "，祝你", with: "，\n祝你") ?? TimetableLogic.greeting(for: now)

        return ZStack(alignment: .top) {
            headerBackground(now: now, festival: festival, vacation: vacation, mascotClearance: mascotClearance)

            VStack(alignment: .leading, spacing: 20) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 5) {
                        Text(greetingSub)
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(.white.opacity(0.88))
                            .lineLimit(2)
                        Text(festival?.label ?? "概览")
                            .font(.system(size: 38, weight: .bold))
                            .foregroundStyle(.white)
                        Text(Self.headerDateFormatter.string(from: now))
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(.white.opacity(0.86))
                    }
                    .shadow(color: .black.opacity(0.28), radius: 6, y: 2)

                    Spacer()

                    headerActions
                }
                .padding(.top, topPadding)

                Spacer(minLength: 88)

                upcomingCoursePreview(plan: plan)
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 24)
        }
        .frame(minHeight: targetHeight)
        .clipShape(
            UnevenRoundedRectangle(
                topLeadingRadius: 0,
                bottomLeadingRadius: 36,
                bottomTrailingRadius: 36,
                topTrailingRadius: 0,
                style: .continuous
            )
        )
    }

    @ViewBuilder
    private func headerBackground(now: Date, festival: FestivalInfo?, vacation: VacationKind?, mascotClearance: CGFloat) -> some View {
        if let cover = app.coverImage {
            ZStack {
                Image(uiImage: cover)
                    .resizable()
                    .scaledToFill()
                LinearGradient(
                    colors: [.black.opacity(0.32), .black.opacity(0.18), .black.opacity(0.62)],
                    startPoint: .top,
                    endPoint: .bottom
                )
            }
        } else {
            ScenicLandscapeView(
                date: now,
                festival: festival,
                vacation: vacation,
                isDark: colorScheme == .dark,
                mascotBottomPadding: mascotClearance
            )
        }
    }

    private var headerActions: some View {
        HStack(spacing: 4) {
            Button {
                Task {
                    await app.syncAll(manual: true)
                    await app.loadPortal()
                }
            } label: {
                Group {
                    if app.isSyncing {
                        ProgressView()
                            .tint(.white)
                    } else {
                        Image(systemName: "arrow.clockwise")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                    }
                }
                .frame(width: 36, height: 36)
            }
            .accessibilityLabel("同步教务数据")

            Menu {
                Button {
                    showPhotoPicker = true
                } label: {
                    Label(app.coverImage == nil ? "设置封面" : "更换封面", systemImage: "photo")
                }
                if app.coverImage != nil {
                    Toggle(isOn: $app.monetEnabled) {
                        Label("莫奈取色", systemImage: "paintpalette")
                    }
                    Button(role: .destructive) {
                        app.setCoverImage(nil)
                    } label: {
                        Label("恢复默认背景", systemImage: "arrow.counterclockwise")
                    }
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white)
                    .frame(width: 36, height: 36)
            }
            .accessibilityLabel("更多选项")
        }
        .padding(.horizontal, 4)
        .padding(.vertical, 2)
        .background(.ultraThinMaterial.opacity(0.65), in: Capsule())
        .environment(\.colorScheme, .dark)
    }

    // MARK: - Upcoming Course Preview

    private func upcomingCoursePreview(plan: UpcomingPlan?) -> some View {
        Button {
            if let plan {
                app.openTimetable(week: plan.targetWeek, day: plan.targetDay)
            } else {
                app.openTimetable()
            }
        } label: {
            VStack(alignment: .leading, spacing: 10) {
                if let plan, let first = plan.entries.first {
                    let timeRange = TimetableLogic.slotTimeRange(for: first)
                    HStack {
                        Text("\(plan.headerPrefix) · \(timeRange.start)-\(timeRange.end)")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.white.opacity(0.86))
                        Spacer()
                        Text(plan.pillLabel)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 4)
                            .background(.white.opacity(0.22), in: Capsule())
                    }

                    HStack(alignment: .center, spacing: 10) {
                        RoundedRectangle(cornerRadius: 2)
                            .fill(AppTheme.courseColor(first.courseName))
                            .frame(width: 4, height: 24)
                        Text(first.courseName)
                            .font(.title3.bold())
                            .foregroundStyle(.white)
                            .lineLimit(2)
                        if first.isExam {
                            headerTag("考试")
                        } else if first.isCustomCourse {
                            headerTag(first.customCategory == "lab" ? "实验" : "自定")
                        } else if first.isRescheduled {
                            headerTag("调课")
                        }
                        Spacer(minLength: 4)
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.75))
                    }

                    HStack(spacing: 12) {
                        Label(first.location.isEmpty ? "地点待定" : first.location, systemImage: "mappin.and.ellipse")
                        if !first.teacher.isEmpty {
                            Label(first.teacher, systemImage: "person")
                        }
                    }
                    .font(.caption)
                    .foregroundStyle(.white.opacity(0.86))
                    .lineLimit(1)

                    if plan.entries.count > 1 {
                        Divider().background(.white.opacity(0.22))
                        ForEach(plan.entries.dropFirst().prefix(2)) { item in
                            let range = TimetableLogic.slotTimeRange(for: item)
                            HStack(spacing: 8) {
                                Text(range.start)
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(.white.opacity(0.78))
                                    .frame(width: 42, alignment: .leading)
                                Text(item.courseName)
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(.white.opacity(0.95))
                                    .lineLimit(1)
                                Spacer()
                                Text(item.location.isEmpty ? "待定" : item.location)
                                    .font(.caption2)
                                    .foregroundStyle(.white.opacity(0.75))
                                    .lineLimit(1)
                            }
                        }
                        if plan.entries.count > 3 {
                            Text("还有 \(plan.entries.count - 3) 节课程 · 点击查看完整课表")
                                .font(.caption2)
                                .foregroundStyle(.white.opacity(0.76))
                        }
                    }
                } else {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(app.timetable.cells.isEmpty && app.isSyncing ? "正在加载今日课程…" : (app.currentWeek > app.semesterTotalWeeks ? "假期快乐" : "今日课程已全部结束"))
                                .font(.headline)
                                .foregroundStyle(.white)
                            Text(app.currentWeek > app.semesterTotalWeeks ? "本学期课程已全部结束，祝你假期快乐！" : "放松一下，或提前浏览本周课表")
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.82))
                        }
                        Spacer()
                        HStack(spacing: 4) {
                            Text("看课表")
                                .font(.caption.weight(.semibold))
                            Image(systemName: "chevron.right")
                                .font(.caption2.weight(.semibold))
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(.white.opacity(0.20), in: Capsule())
                    }
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.black.opacity(app.coverImage == nil ? 0.16 : 0.30), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func headerTag(_ text: String) -> some View {
        Text(text)
            .font(.caption2.weight(.semibold))
            .foregroundStyle(.white)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(.white.opacity(0.24), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
    }

    // MARK: - 2-Column Waterfall Bento Grid

    private var waterfallGrid: some View {
        let isWide = horizontalSizeClass == .regular
        return Group {
            if isWide {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 220), spacing: 12, alignment: .top)], spacing: 12) {
                    gpaCard
                    weekCard
                    examCard
                    portalCard
                    classroomCard
                    creditsCard
                    teachingProcessCard
                    moreToolsCard
                    scoresCard
                    nekoHubCard
                    if let notice = app.notices.first { noticeCard(notice) }
                    campusServicesCard
                }
            } else {
                HStack(alignment: .top, spacing: 12) {
                    VStack(spacing: 12) {
                        gpaCard
                        examCard
                        classroomCard
                        teachingProcessCard
                        scoresCard
                        if let notice = app.notices.first { noticeCard(notice) }
                    }
                    .frame(maxWidth: .infinity)

                    VStack(spacing: 12) {
                        weekCard
                        portalCard
                        creditsCard
                        moreToolsCard
                        nekoHubCard
                        campusServicesCard
                    }
                    .frame(maxWidth: .infinity)
                }
            }
        }
    }

    // MARK: - Individual Bento Cards

    private var gpaCard: some View {
        Button {
            app.academicInitializedForStudent = app.studentId.isEmpty ? "default" : app.studentId
            app.academicSegment = 0
            app.selectedTab = .academic
        } label: {
            TintedCard(tint: app.monetEnabled ? app.coverSeed : AppTheme.brand, padding: 14) {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Text("总 GPA")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.primary)
                        Spacer()
                        Button {
                            showGpaHelp = true
                        } label: {
                            Image(systemName: "questionmark.circle")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.plain)
                    }
                    HStack(alignment: .firstTextBaseline, spacing: 4) {
                        Text(app.stats.courseCount > 0 ? String(format: "%.2f", app.stats.gpa) : "--")
                            .font(.system(size: 32, weight: .bold, design: .rounded))
                            .foregroundStyle(.primary)
                        Text("/ 5.0")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                    }
                    ProgressView(value: min(5.0, max(0, app.stats.gpa)), total: 5.0)
                        .tint(app.monetEnabled ? app.coverSeed : AppTheme.brand)
                    StatusPill(
                        text: app.stats.courseCount > 0 ? String(format: "均分 %.1f", app.stats.weightedAvg) : "暂无成绩",
                        color: app.monetEnabled ? app.coverSeed : AppTheme.brand
                    )
                }
            }
        }
        .buttonStyle(.plain)
    }

    private var weekCard: some View {
        let total = max(1, app.semesterTotalWeeks)
        let active = min(app.currentWeek, total)
        let percent = Int((Double(active) / Double(total) * 100).rounded())
        return Button {
            app.openTimetable()
        } label: {
            TintedCard(tint: .teal, padding: 14) {
                VStack(alignment: .leading, spacing: 10) {
                    Label("学期进度", systemImage: "calendar")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text(app.currentWeek <= total ? "第 \(app.currentWeek) 周" : "假期中")
                        .font(.title2.bold())
                        .foregroundStyle(.primary)
                    Text("共 \(total) 教学周 · \(percent)%")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    ProgressView(value: Double(active), total: Double(total))
                        .tint(.teal)
                }
            }
        }
        .buttonStyle(.plain)
    }

    private var examCard: some View {
        Button {
            app.academicInitializedForStudent = app.studentId.isEmpty ? "default" : app.studentId
            app.academicSegment = 1
            app.selectedTab = .academic
        } label: {
            if let next = app.upcomingExams.first {
                let urgent = next.countdownDays <= 3
                let color: Color = urgent ? .red : .orange
                TintedCard(tint: color, padding: 14) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text("近期考试")
                                .font(.subheadline.weight(.semibold))
                            Spacer()
                            if urgent {
                                StatusPill(text: "临近", color: .red)
                            }
                        }
                        HStack(alignment: .firstTextBaseline, spacing: 4) {
                            if next.countdownDays <= 0 {
                                Text("今天")
                                    .font(.title.bold())
                                    .foregroundStyle(color)
                            } else {
                                Text("\(next.countdownDays)")
                                    .font(.system(size: 30, weight: .bold, design: .rounded))
                                    .foregroundStyle(color)
                                Text("天后")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.secondary)
                            }
                        }
                        Text(next.courseName)
                            .font(.subheadline.weight(.semibold))
                            .lineLimit(2)
                        Text(next.location.isEmpty ? next.time : next.location)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
            } else {
                featureCard(
                    title: "考试日程",
                    subtitle: "近期暂无待考科目",
                    badge: nil,
                    systemImage: "calendar.badge.checkmark",
                    tint: .orange
                )
            }
        }
        .buttonStyle(.plain)
    }

    private var portalCard: some View {
        Button { app.openSecondary(.portalNews) } label: {
            featureCard(
                title: "教务动态",
                subtitle: "公告、新闻与教学成果，免登录可查看",
                badge: nil,
                systemImage: "megaphone.fill",
                tint: AppTheme.brand
            )
        }
        .buttonStyle(.plain)
    }

    private var classroomCard: some View {
        Button { app.openSecondary(.classrooms) } label: {
            featureCard(
                title: "空教室",
                subtitle: app.defaultBuildingName.isEmpty ? "查找当前空闲自习室" : app.defaultBuildingName,
                badge: app.defaultBuildingName.isEmpty ? "自习推荐" : "默认教学楼",
                systemImage: "door.left.hand.open",
                tint: .teal
            )
        }
        .buttonStyle(.plain)
    }

    private var creditsCard: some View {
        let earned = app.credits.earnedTotal
        let required = app.credits.requiredTotal
        return Button { app.openSecondary(.program) } label: {
            GlassCard(padding: 14) {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        IconTile(systemImage: "bookmark.fill", tint: AppTheme.brand, size: 36)
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.tertiary)
                    }
                    Text("培养方案学分")
                        .font(.subheadline.weight(.semibold))
                    HStack(alignment: .firstTextBaseline, spacing: 3) {
                        Text(earned > 0 ? formatCleanNumber(earned) : "--")
                            .font(.title2.bold())
                        if required > 0 {
                            Text("/ \(formatCleanNumber(required))")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    if required > 0 {
                        ProgressView(value: Double(app.credits.completionPercent), total: 100)
                            .tint(AppTheme.brand)
                        Text("已完成 \(app.credits.completionPercent)%")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .buttonStyle(.plain)
    }

    private var teachingProcessCard: some View {
        Button { app.openSecondary(.teachingProcess) } label: {
            featureCard(
                title: "教学进程",
                subtitle: app.selectedProcessClass.isEmpty ? "校历周次与学期安排" : app.selectedProcessClass,
                badge: app.selectedProcessClass.isEmpty ? "校历视图" : "我的班级",
                systemImage: "list.bullet.clipboard.fill",
                tint: .orange
            )
        }
        .buttonStyle(.plain)
    }

    private var moreToolsCard: some View {
        GlassCard(padding: 12) {
            VStack(alignment: .leading, spacing: 10) {
                Text("教务工具")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 2)
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                    miniToolTile("课程名录", systemImage: "book.closed.fill", tint: AppTheme.brand) {
                        app.openSecondary(.courses)
                    }
                    miniToolTile("教学评价", systemImage: "star.bubble.fill", tint: .orange) {
                        app.openSecondary(.evaluation)
                    }
                    miniToolTile("资料查找", systemImage: "folder.fill", tint: .teal) {
                        app.openSecondary(.resources)
                    }
                    miniToolTile("课程库", systemImage: "magnifyingglass", tint: .indigo) {
                        app.openSecondary(.courseLibrary)
                    }
                }
            }
        }
    }

    private var scoresCard: some View {
        Button {
            app.academicInitializedForStudent = app.studentId.isEmpty ? "default" : app.studentId
            app.academicSegment = 0
            app.selectedTab = .academic
        } label: {
            featureCard(
                title: "成绩单",
                subtitle: "GPA、学分与成绩明细",
                badge: "学业",
                systemImage: "chart.bar.doc.horizontal.fill",
                tint: .teal
            )
        }
        .buttonStyle(.plain)
    }

    private var nekoHubCard: some View {
        Button { app.openSecondary(.nekoHub) } label: {
            featureCard(
                title: "NekoHub",
                subtitle: "学习资料共享平台",
                badge: "校园社区",
                systemImage: "pawprint.fill",
                tint: .pink
            )
        }
        .buttonStyle(.plain)
    }

    private func noticeCard(_ notice: NoticeItem) -> some View {
        Button { selectedNotice = notice } label: {
            GlassCard(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        StatusPill(text: "教务通知", color: AppTheme.brand, systemImage: "megaphone.fill")
                        Spacer()
                        if app.notices.count > 1 {
                            Text("\(app.notices.count) 条")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                    }
                    Text(notice.title)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(3)
                        .foregroundStyle(.primary)
                    if !notice.date.isEmpty {
                        Text(notice.date)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .buttonStyle(.plain)
    }

    private var campusServicesCard: some View {
        Button { app.openSecondary(.campusServices) } label: {
            featureCard(
                title: "校园服务",
                subtitle: "学校官网、办事大厅、教师主页与图书馆",
                badge: "校内直达",
                systemImage: "globe",
                tint: .blue
            )
        }
        .buttonStyle(.plain)
    }

    private func featureCard(title: String, subtitle: String, badge: String?, systemImage: String, tint: Color) -> some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top) {
                    IconTile(systemImage: systemImage, tint: tint, size: 38)
                    Spacer()
                    Image(systemName: "arrow.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.tertiary)
                }
                Text(title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.primary)
                Text(subtitle)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
                if let badge {
                    StatusPill(text: badge, color: tint)
                }
            }
        }
    }

    private func miniToolTile(_ title: String, systemImage: String, tint: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                IconTile(systemImage: systemImage, tint: tint, size: 40)
                Text(title)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(.primary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func averageColor(_ image: UIImage) -> Color {
        guard let cg = image.cgImage else { return AppTheme.brand }
        let width = 8, height = 8
        var data = [UInt8](repeating: 0, count: width * height * 4)
        let ctx = CGContext(
            data: &data,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: width * 4,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        )
        ctx?.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        var r = 0, g = 0, b = 0
        for i in stride(from: 0, to: data.count, by: 4) {
            r += Int(data[i])
            g += Int(data[i + 1])
            b += Int(data[i + 2])
        }
        let count = width * height
        return Color(red: Double(r / count) / 255, green: Double(g / count) / 255, blue: Double(b / count) / 255)
    }
}

struct NoticeDetailSheet: View {
    @Environment(\.dismiss) private var dismiss
    let notice: NoticeItem

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if !notice.date.isEmpty {
                        StatusPill(text: "发布 \(notice.date)", color: AppTheme.brand)
                    }
                    Text(notice.title)
                        .font(.title3.bold())
                    Divider()
                    Text(notice.content.isEmpty ? "暂无正文内容" : notice.content)
                        .font(.body)
                        .foregroundStyle(.primary)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle("教务通知")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
