import PhotosUI
import SwiftUI
import UIKit

struct DashboardView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.tabBarPlacement) private var tabBarPlacement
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
            let reserved = geo.adaptiveReservedMetrics()
            let isRegular = horizontalSizeClass == .regular
            let isLandscapeCompact = verticalSizeClass == .compact
            let isWideHero = geo.size.width >= 640 || isLandscapeCompact || reserved.hasActiveDivision
            let targetHeaderHeight: CGFloat = {
                if isLandscapeCompact {
                    return max(240, min(300, geo.size.height * 0.68))
                }
                if isRegular {
                    return max(300, min(380, geo.size.height * 0.36))
                }
                return max(460, geo.size.height * 0.60)
            }()
            let topTabBarFloor: CGFloat = (tabBarPlacement == .topBar) ? 84 : (isLandscapeCompact ? 16 : 44)
            let topSafe = max(geo.safeAreaInsets.top, reserved.topOcclusionInset, topTabBarFloor)
            let leadingSafe = max(geo.safeAreaInsets.leading, reserved.leadingOcclusionInset)
            let trailingSafe = max(geo.safeAreaInsets.trailing, reserved.trailingOcclusionInset)

            ScrollView {
                VStack(spacing: isRegular ? 16 : 14) {
                    heroHeader(
                        containerWidth: geo.size.width,
                        targetHeight: targetHeaderHeight,
                        topPadding: topSafe + (isLandscapeCompact ? 10 : 14),
                        leadingPadding: (isRegular ? 28 : 20) + leadingSafe,
                        trailingPadding: (isRegular ? 28 : 20) + trailingSafe,
                        isWideHero: isWideHero,
                        division: reserved.division
                    )
                    waterfallGrid(availableWidth: geo.size.width)
                        .padding(.leading, (isRegular ? 20 : 12) + leadingSafe)
                        .padding(.trailing, (isRegular ? 20 : 12) + trailingSafe)
                }
                .adaptiveScrollBottomPadding(compact: 124, regular: 36)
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
        .alert(L10n.t("GPA 计算说明", "About GPA Calculation"), isPresented: $showGpaHelp) {
            Button(L10n.t("知道了", "Got It"), role: .cancel) {}
        } message: {
            Text(L10n.t("首页展示必修课平均学分绩点（5.0 分制）。学位绩点、推免成绩条件自检与学业风险预警可在「学业 → 成绩单 → 特色算法详情」查看。", "Displays your required-course GPA (5.0 Scale). View Degree GPA, Postgraduate Recommendation checks, and Academic Probation Warnings under Academics → Transcript."))
        }
        .sheet(item: $selectedNotice) { notice in
            NoticeDetailSheet(notice: notice)
        }
    }

    // MARK: - Adaptive Top Header (Scenic Landscape + Holiday Mascots + Fold/Occlusion Awareness)

    private func heroHeader(
        containerWidth: CGFloat,
        targetHeight: CGFloat,
        topPadding: CGFloat,
        leadingPadding: CGFloat,
        trailingPadding: CGFloat,
        isWideHero: Bool,
        division: AdaptiveDivisionState
    ) -> some View {
        let now = Date()
        let festival = FestivalTheme.current(date: now)
        let vacation = festival == nil && isBreak ? FestivalTheme.vacation(date: now, currentWeek: app.currentWeek, totalWeeks: app.semesterTotalWeeks) : nil
        let plan = app.nextAgenda(now: now)
        let mascotClearance: CGFloat = {
            if isWideHero { return 22 }
            guard let plan else { return 118 }
            if plan.entries.count > 2 { return 212 }
            if plan.entries.count > 1 { return 188 }
            return 146
        }()
        let mascotTrailing: CGFloat = isWideHero ? min(containerWidth * 0.44, 448) : 18
        let greetingSub = festival.map {
            $0.subtitle.replacingOccurrences(of: "，祝你", with: "，\n祝你")
        } ?? TimetableLogic.greeting(for: now)
        let foldGap: CGFloat = {
            if case .vertical(let rect) = division {
                return max(24, rect.width + 16)
            }
            return 24
        }()

        return ZStack(alignment: .top) {
            headerBackground(
                now: now,
                festival: festival,
                vacation: vacation,
                mascotClearance: mascotClearance,
                mascotTrailing: mascotTrailing
            )

            Group {
                if isWideHero {
                    VStack(alignment: .leading, spacing: 14) {
                        HStack(alignment: .center, spacing: 12) {
                            #if DEBUG
                            if app.showsDemoBanner {
                                DemoBanner()
                            }
                            #endif
                            Spacer()
                            headerActions
                        }
                        .padding(.top, topPadding)

                        Spacer(minLength: 16)

                        HStack(alignment: .bottom, spacing: foldGap) {
                            VStack(alignment: .leading, spacing: 6) {
                                Text(greetingSub)
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(.white.opacity(0.88))
                                    .lineLimit(2)
                                Text(festival?.label ?? L10n.t("概览", "Overview"))
                                    .font(.system(size: 40, weight: .bold))
                                    .foregroundStyle(.white)
                                Text(L10n.headerDate(now))
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(.white.opacity(0.86))
                            }
                            .shadow(color: .black.opacity(0.28), radius: 6, y: 2)
                            .frame(maxWidth: .infinity, alignment: .leading)

                            upcomingCoursePreview(plan: plan)
                                .frame(maxWidth: min(420, containerWidth * 0.48))
                        }
                    }
                    .frame(maxWidth: 1240)
                    .frame(maxWidth: .infinity)
                } else {
                    VStack(alignment: .leading, spacing: 16) {
                        if app.showsDemoBanner {
                            AppStatusBannerBar(compactPadding: true)
                        }

                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 5) {
                                Text(greetingSub)
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(.white.opacity(0.88))
                                    .lineLimit(2)
                                Text(festival?.label ?? L10n.t("概览", "Overview"))
                                    .font(.system(size: 38, weight: .bold))
                                    .foregroundStyle(.white)
                                Text(L10n.headerDate(now))
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(.white.opacity(0.86))
                            }
                            .shadow(color: .black.opacity(0.28), radius: 6, y: 2)

                            Spacer()

                            headerActions
                        }

                        Spacer(minLength: 88)

                        upcomingCoursePreview(plan: plan)
                    }
                    .padding(.top, topPadding)
                }
            }
            .padding(.leading, leadingPadding)
            .padding(.trailing, trailingPadding)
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
    private func headerBackground(
        now: Date,
        festival: FestivalInfo?,
        vacation: VacationKind?,
        mascotClearance: CGFloat,
        mascotTrailing: CGFloat
    ) -> some View {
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
                mascotBottomPadding: mascotClearance,
                mascotTrailingPadding: mascotTrailing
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
            .accessibilityLabel(L10n.t("同步教务数据", "Sync Academic Data"))

            Menu {
                Button {
                    showPhotoPicker = true
                } label: {
                    Label(app.coverImage == nil ? L10n.t("设置封面", "Set Cover") : L10n.t("更换封面", "Change Cover"), systemImage: "photo")
                }
                if app.coverImage != nil {
                    Toggle(isOn: $app.monetEnabled) {
                        Label(L10n.t("莫奈取色", "Dynamic Color"), systemImage: "paintpalette")
                    }
                    Button(role: .destructive) {
                        app.setCoverImage(nil)
                    } label: {
                        Label(L10n.t("恢复默认背景", "Reset Background"), systemImage: "arrow.counterclockwise")
                    }
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white)
                    .frame(width: 36, height: 36)
            }
            .accessibilityLabel(L10n.t("更多选项", "More Options"))
        }
        .padding(.horizontal, 4)
        .padding(.vertical, 2)
        .background(.ultraThinMaterial.opacity(0.65), in: Capsule())
        .environment(\.colorScheme, .dark)
    }

    // MARK: - Upcoming Course Preview

    private var isBreak: Bool {
        app.activeWeek == nil && app.upcomingExams.isEmpty && SchoolCalendar.currentSemester() != nil &&
            SchoolCalendar.weekOn() == nil
    }

    private func upcomingCoursePreview(plan: UpcomingPlan?) -> some View {
        Button {
            if plan?.entries.first?.isExam == true {
                app.academicInitializedForStudent = app.studentId.isEmpty ? "default" : app.studentId
                app.academicSegment = 1
                app.selectedTab = .academic
            } else if let plan {
                app.openTimetable(week: plan.targetWeek, day: plan.targetDay)
            } else {
                app.openTimetable()
            }
        } label: {
            VStack(alignment: .leading, spacing: 10) {
                if let plan, let first = plan.entries.first {
                    let timeRange = TimetableLogic.slotTimeRange(for: first)
                    HStack {
                        Text("\(plan.headerPrefix) · " + (first.isExam && first.customStartTime.isEmpty ? L10n.t("时间待定", "Time TBD") : "\(timeRange.start)-\(timeRange.end)"))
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
                            headerTag(L10n.t("考试", "Exam"))
                        } else if first.isCustomCourse {
                            headerTag(first.customCategory == "lab" ? L10n.t("实验", "Lab") : L10n.t("自定", "Custom"))
                        } else if first.isRescheduled {
                            headerTag(L10n.t("调课", "Moved"))
                        }
                        Spacer(minLength: 4)
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.75))
                    }

                    HStack(spacing: 12) {
                        Label(first.location.isEmpty ? L10n.t("地点待定", "Room TBD") : first.location, systemImage: "mappin.and.ellipse")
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
                                Text((item.isExam ? L10n.t("考试 · ", "Exam · ") : "") + item.courseName)
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(.white.opacity(0.95))
                                    .lineLimit(1)
                                Spacer()
                                Text(item.location.isEmpty ? L10n.t("待定", "TBD") : item.location)
                                    .font(.caption2)
                                    .foregroundStyle(.white.opacity(0.75))
                                    .lineLimit(1)
                            }
                        }
                        if plan.entries.count > 3 {
                            Text(L10n.isEnglish ? "+\(plan.entries.count - 3) more · Tap for full schedule" : "还有 \(plan.entries.count - 3) 节课程 · 点击查看完整课表")
                                .font(.caption2)
                                .foregroundStyle(.white.opacity(0.76))
                        }
                    }
                } else {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(app.timetable.cells.isEmpty && app.isSyncing ? L10n.t("正在加载今日课程…", "Loading today's classes…") : (isBreak ? L10n.t("假期快乐", "Happy Break") : L10n.t("今日课程已全部结束", "All Done for Today")))
                                .font(.headline)
                                .foregroundStyle(.white)
                            Text(isBreak ? L10n.t("本学期课程已全部结束，祝你假期快乐！", "All classes for this term have ended. Enjoy your break!") : L10n.t("放松一下，或提前浏览本周课表", "Take a break, or preview this week's schedule."))
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.82))
                        }
                        Spacer()
                        HStack(spacing: 4) {
                            Text(L10n.t("看课表", "Schedule"))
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

    // MARK: - Adaptive Multi-Column Waterfall Bento Grid

    private func waterfallGrid(availableWidth: CGFloat) -> some View {
        let isThreeColumn = availableWidth >= 960
        let spacing: CGFloat = horizontalSizeClass == .regular ? 14 : 12

        return Group {
            if isThreeColumn {
                HStack(alignment: .top, spacing: spacing) {
                    VStack(spacing: spacing) {
                        gpaCard
                        classroomCard
                        scoresCard
                        if let notice = app.notices.first { noticeCard(notice) }
                    }
                    .frame(maxWidth: .infinity)

                    VStack(spacing: spacing) {
                        weekCard
                        creditsCard
                        moreToolsCard
                        nekoHubCard
                    }
                    .frame(maxWidth: .infinity)

                    VStack(spacing: spacing) {
                        examCard
                        portalCard
                        teachingProcessCard
                        campusServicesCard
                    }
                    .frame(maxWidth: .infinity)
                }
                .adaptiveReadableWidth(1240)
            } else {
                HStack(alignment: .top, spacing: spacing) {
                    VStack(spacing: spacing) {
                        gpaCard
                        examCard
                        classroomCard
                        teachingProcessCard
                        scoresCard
                        if let notice = app.notices.first { noticeCard(notice) }
                    }
                    .frame(maxWidth: .infinity)

                    VStack(spacing: spacing) {
                        weekCard
                        portalCard
                        creditsCard
                        moreToolsCard
                        nekoHubCard
                        campusServicesCard
                    }
                    .frame(maxWidth: .infinity)
                }
                .adaptiveReadableWidth(960)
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
                        Text(L10n.t("必修 GPA", "Required GPA"))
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
                        Text(app.stats.gpaAvailable ? String(format: "%.2f", app.stats.gpa) : "—")
                            .font(.system(size: 32, weight: .bold, design: .rounded))
                            .foregroundStyle(.primary)
                        Text("/ 5.0")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                    }
                    if app.stats.gpaAvailable {
                        ProgressView(value: min(5.0, max(0, app.stats.gpa)), total: 5.0)
                            .tint(app.monetEnabled ? app.coverSeed : AppTheme.brand)
                    }
                    StatusPill(
                        text: app.stats.gpaAvailable
                            ? (L10n.isEnglish ? String(format: "Avg %.1f · %d courses", app.stats.weightedAvg, app.stats.gradedCourseCount) : String(format: "均分 %.1f · %d 门", app.stats.weightedAvg, app.stats.gradedCourseCount))
                            : L10n.t("暂无已出分必修成绩", "No graded required courses"),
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
                    Label(L10n.t("学期进度", "Semester Progress"), systemImage: "calendar")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text(app.activeWeek.map { L10n.weekLabel($0) } ?? (isBreak ? L10n.t("假期中", "Break") : L10n.t("非教学周或周次未知", "No confirmed teaching week")))
                        .font(.title2.bold())
                        .foregroundStyle(.primary)
                    Text(L10n.isEnglish ? "\(total) Teaching Weeks · \(percent)%" : "共 \(total) 教学周 · \(percent)%")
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
                            Text(L10n.t("近期考试", "Upcoming Exam"))
                                .font(.subheadline.weight(.semibold))
                            Spacer()
                            if urgent {
                                StatusPill(text: L10n.t("临近", "Soon"), color: .red)
                            }
                        }
                        HStack(alignment: .firstTextBaseline, spacing: 4) {
                            if next.countdownDays <= 0 {
                                Text(L10n.t("今天", "Today"))
                                    .font(.title.bold())
                                    .foregroundStyle(color)
                            } else {
                                Text("\(next.countdownDays)")
                                    .font(.system(size: 30, weight: .bold, design: .rounded))
                                    .foregroundStyle(color)
                                Text(L10n.t("天后", next.countdownDays == 1 ? "day" : "days"))
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.secondary)
                            }
                        }
                        Text(next.courseName)
                            .font(.subheadline.weight(.semibold))
                            .lineLimit(2)
                        if app.isLoggedIn && !app.isDemoMode && !app.sessionExpired && !app.isSyncing && !app.studentId.isEmpty && app.examScheduleOwner == app.studentId {
                            if let overlap = ExamRoomReminder.overlap(app.exams, updated:app.examScheduleCheckedAt, failed:app.syncBannerIsError, now:Date()) {
                                Label(overlap.label, systemImage:"calendar.badge.exclamationmark")
                                    .font(.caption).foregroundStyle(.primary).fixedSize(horizontal:false,vertical:true)
                            } else if ExamRoomReminder.needed(app.exams, updated:app.examScheduleCheckedAt, failed:app.syncBannerIsError, now:Date()) {
                                Label(L10n.t("有场考试还没写考场，出发前再核对。", "An exam room is not listed yet — double-check before leaving."), systemImage:"location.magnifyingglass")
                                    .font(.caption).foregroundStyle(.primary).fixedSize(horizontal:false,vertical:true)
                            }
                        }
                        Text(next.location.isEmpty ? next.time : next.location)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
            } else {
                featureCard(
                    title: L10n.t("考试日程", "Exams"),
                    subtitle: L10n.t("近期暂无待考科目", "No upcoming exams"),
                    badge: nil,
                    systemImage: "calendar.badge.checkmark",
                    tint: .orange
                )
            }
        }
        .buttonStyle(.plain)
        .id(app.effectiveLanguage)
    }

    private var portalCard: some View {
        Button { app.openSecondary(.portalNews) } label: {
            featureCard(
                title: L10n.t("教务动态", "Academic News"),
                subtitle: L10n.t("公告、新闻与教学成果，免登录可查看", "Notices, news, and highlights"),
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
                title: L10n.t("空教室", "Available Classrooms"),
                subtitle: app.defaultBuildingName.isEmpty ? L10n.t("查找当前空闲自习室", "Find open study rooms now") : app.defaultBuildingName,
                badge: app.defaultBuildingName.isEmpty ? L10n.t("自习推荐", "Study") : L10n.t("默认教学楼", "Default"),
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
                    Text(L10n.t("培养方案学分", "Plan Credits"))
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
                        Text(L10n.isEnglish ? "\(app.credits.completionPercent)% Completed" : "已完成 \(app.credits.completionPercent)%")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .buttonStyle(.plain)
    }

    private var teachingProcessCard: some View {
        let className = app.confirmedProcessClass?.name ?? ""
        return Button { app.openSecondary(.teachingProcess) } label: {
            featureCard(
                title: L10n.t("教学进程", "Academic Calendar & Phases"),
                subtitle: className.isEmpty ? L10n.t("校历周次与学期安排", "Term timeline & weeks") : className,
                badge: className.isEmpty ? L10n.t("校历视图", "Calendar") : L10n.t("我的班级", "My Class"),
                systemImage: "list.bullet.clipboard.fill",
                tint: .orange
            )
        }
        .buttonStyle(.plain)
    }

    private var moreToolsCard: some View {
        GlassCard(padding: 12) {
            VStack(alignment: .leading, spacing: 10) {
                Text(L10n.t("教务工具", "Academic Tools"))
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 2)
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                    miniToolTile(L10n.t("课程名录", "Courses"), systemImage: "book.closed.fill", tint: AppTheme.brand) {
                        app.openSecondary(.courses)
                    }
                    miniToolTile(L10n.t("教学评价", "Evaluation"), systemImage: "star.bubble.fill", tint: .orange) {
                        app.openSecondary(.evaluation)
                    }
                    miniToolTile(L10n.t("资料查找", "Resources"), systemImage: "folder.fill", tint: .teal) {
                        app.openSecondary(.resources)
                    }
                    miniToolTile(L10n.t("课程库", "Catalog"), systemImage: "magnifyingglass", tint: .indigo) {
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
                title: L10n.t("成绩单", "Transcript"),
                subtitle: L10n.t("GPA、学分与成绩明细", "GPA, credits & grade details"),
                badge: L10n.t("学业", "Academics"),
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
                subtitle: L10n.t("学习资料共享平台", "Student resource sharing hub"),
                badge: L10n.t("校园社区", "Community"),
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
                        StatusPill(text: L10n.t("教务通知", "Academic Notice"), color: AppTheme.brand, systemImage: "megaphone.fill")
                        Spacer()
                        if app.notices.count > 1 {
                            Text(L10n.isEnglish ? "\(app.notices.count) items" : "\(app.notices.count) 条")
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
                title: L10n.t("校园服务", "Campus Services"),
                subtitle: L10n.t("学校官网、办事大厅、教师主页与图书馆", "Official site, portal, faculty & library"),
                badge: L10n.t("校内直达", "Direct"),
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
                        StatusPill(text: L10n.isEnglish ? "Posted \(notice.date)" : "发布 \(notice.date)", color: AppTheme.brand)
                    }
                    Text(notice.title)
                        .font(.title3.bold())
                    Divider()
                    Text(notice.content.isEmpty ? L10n.t("暂无正文内容", "No content available.") : notice.content)
                        .font(.body)
                        .foregroundStyle(.primary)
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle(L10n.t("教务通知", "Academic Notice"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("关闭", "Close")) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
    }
}
