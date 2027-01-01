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
    @State private var showLandscapeThemes = false
    @State private var showGpaHelp = false
    @State private var selectedNotice: NoticeItem?

    // MARK: - Dashboard Customization State (Aligned with Android DashboardScreen)
    @State private var isCustomizing = false
    @State private var draftCardOrder: [DashboardCardId] = DashboardCardId.defaultOrder
    @State private var draftHiddenItems: Set<String> = []
    @State private var draftHeaderExtraHeight: CGFloat = DashboardHeaderHeightDefaults.defaultExtra
    @State private var headerDragStartExtra: CGFloat = DashboardHeaderHeightDefaults.defaultExtra
    @State private var rawHeaderDragExtra: CGFloat = DashboardHeaderHeightDefaults.defaultExtra
    @State private var isHeaderResizing = false
    @State private var draggingCard: DashboardCardId?
    @State private var showComponentLibrary = false
    @State private var showDiscardCustomizeAlert = false

    private var activeCardOrder: [DashboardCardId] {
        isCustomizing ? draftCardOrder : app.dashboardCardOrder
    }

    private var activeHiddenItems: Set<String> {
        isCustomizing ? draftHiddenItems : app.dashboardHiddenItems
    }

    private var showHeaderGreeting: Bool {
        DashboardHiddenItems.isHeaderGreetingVisible(activeHiddenItems)
    }

    private var showHeaderCourses: Bool {
        DashboardHiddenItems.isHeaderCoursesVisible(activeHiddenItems)
    }

    private var removedLibraryItems: [DashboardLibraryItem] {
        DashboardHiddenItems.removedLibraryItems(activeHiddenItems, hasLatestNotice: app.notices.first != nil)
    }

    private var hasUnsavedCustomizationChanges: Bool {
        draftCardOrder != app.dashboardCardOrder ||
            draftHiddenItems != app.dashboardHiddenItems ||
            abs(draftHeaderExtraHeight - app.dashboardHeaderExtraHeight) > 0.5
    }

    private func enterCustomizeMode(minExtra: CGFloat, maxExtra: CGFloat) {
        draftCardOrder = app.dashboardCardOrder
        draftHiddenItems = app.dashboardHiddenItems
        let clamped = DashboardHeaderHeightDefaults.clamp(app.dashboardHeaderExtraHeight, minExtra: minExtra, maxExtra: maxExtra)
        draftHeaderExtraHeight = clamped
        rawHeaderDragExtra = clamped
        isHeaderResizing = false
        draggingCard = nil
        withAnimation(.spring(response: 0.34, dampingFraction: 0.84)) {
            isCustomizing = true
        }
    }

    private func saveCustomization(minExtra: CGFloat, maxExtra: CGFloat) {
        let clamped = DashboardHeaderHeightDefaults.clamp(draftHeaderExtraHeight, minExtra: minExtra, maxExtra: maxExtra)
        app.saveDashboardCustomization(order: draftCardOrder, hidden: draftHiddenItems, headerExtraHeight: clamped)
        showComponentLibrary = false
        draggingCard = nil
        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
            isCustomizing = false
        }
    }

    private func resetCustomizationDraft() {
        withAnimation(.spring(response: 0.34, dampingFraction: 0.82)) {
            draftCardOrder = DashboardCardId.defaultOrder
            draftHiddenItems = []
            draftHeaderExtraHeight = DashboardHeaderHeightDefaults.defaultExtra
            rawHeaderDragExtra = DashboardHeaderHeightDefaults.defaultExtra
        }
    }

    private func requestCancelCustomization() {
        if hasUnsavedCustomizationChanges {
            showDiscardCustomizeAlert = true
        } else {
            discardCustomization()
        }
    }

    private func discardCustomization() {
        showComponentLibrary = false
        draggingCard = nil
        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
            isCustomizing = false
        }
    }

    private func removeHeaderItem(_ item: DashboardHeaderItemId) {
        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
            draftHiddenItems.insert(item.key)
        }
    }

    private func removeCard(_ card: DashboardCardId) {
        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
            draftHiddenItems.insert(card.key)
        }
    }

    private func restoreLibraryItem(_ item: DashboardLibraryItem) {
        withAnimation(.spring(response: 0.34, dampingFraction: 0.84)) {
            draftHiddenItems.remove(item.key)
            if case .card(let cardId) = item {
                draftCardOrder = DashboardCardId.moveToEnd(draftCardOrder, card: cardId)
            }
        }
        if removedLibraryItems.isEmpty {
            showComponentLibrary = false
        }
    }

    var body: some View {
        GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let isRegular = horizontalSizeClass == .regular
            let isLandscapeCompact = verticalSizeClass == .compact
            let isWideHero = geo.size.width >= 640 || isLandscapeCompact || reserved.hasActiveDivision
            let fullScreenHeight = geo.size.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom
            let baseHeaderHeight = DashboardHeaderHeightDefaults.baseHeight(
                screenHeight: fullScreenHeight,
                wide: isRegular,
                landscapeCompact: isLandscapeCompact
            )
            let minExtra = DashboardHeaderHeightDefaults.minExtraForScreen(
                screenHeight: fullScreenHeight,
                wide: isRegular,
                landscapeCompact: isLandscapeCompact
            )
            let maxExtra = DashboardHeaderHeightDefaults.maxExtraForScreen(screenHeight: fullScreenHeight)
            let effectiveExtra: CGFloat = {
                if isCustomizing {
                    return isHeaderResizing
                        ? DashboardHeaderHeightDefaults.withRubberBand(rawHeaderDragExtra, minExtra: minExtra, maxExtra: maxExtra)
                        : DashboardHeaderHeightDefaults.clamp(draftHeaderExtraHeight, minExtra: minExtra, maxExtra: maxExtra)
                }
                return DashboardHeaderHeightDefaults.clamp(app.dashboardHeaderExtraHeight, minExtra: minExtra, maxExtra: maxExtra)
            }()
            let targetHeaderHeight = baseHeaderHeight + effectiveExtra

            let topTabBarFloor: CGFloat = (tabBarPlacement == .topBar) ? 84 : (isLandscapeCompact ? 16 : 44)
            let topSafe = max(geo.safeAreaInsets.top, reserved.topOcclusionInset, topTabBarFloor)
            let leadingSafe = max(geo.safeAreaInsets.leading, reserved.leadingOcclusionInset)
            let trailingSafe = max(geo.safeAreaInsets.trailing, reserved.trailingOcclusionInset)

            ZStack(alignment: .bottom) {
                ScrollView {
                    VStack(spacing: isRegular ? 16 : 14) {
                        VStack(spacing: 0) {
                            heroHeader(
                                containerWidth: geo.size.width,
                                targetHeight: targetHeaderHeight,
                                topPadding: topSafe + (isLandscapeCompact ? 10 : 14),
                                leadingPadding: (isRegular ? 28 : 20) + leadingSafe,
                                trailingPadding: (isRegular ? 28 : 20) + trailingSafe,
                                isWideHero: isWideHero,
                                division: reserved.division,
                                onEnterCustomize: { enterCustomizeMode(minExtra: minExtra, maxExtra: maxExtra) }
                            )

                            if isCustomizing {
                                DashboardHeaderResizeHandleView(
                                    atMinBound: rawHeaderDragExtra <= minExtra + 0.5,
                                    atMaxBound: rawHeaderDragExtra >= maxExtra - 0.5,
                                    isDragging: $isHeaderResizing,
                                    onDragStart: {
                                        headerDragStartExtra = draftHeaderExtraHeight
                                        rawHeaderDragExtra = draftHeaderExtraHeight
                                    },
                                    onDragTranslation: { translationY in
                                        rawHeaderDragExtra = headerDragStartExtra + translationY
                                    },
                                    onDragEnd: {
                                        let clamped = DashboardHeaderHeightDefaults.clamp(
                                            rawHeaderDragExtra,
                                            minExtra: minExtra,
                                            maxExtra: maxExtra
                                        )
                                        withAnimation(.spring(response: 0.32, dampingFraction: 0.78)) {
                                            draftHeaderExtraHeight = clamped
                                            rawHeaderDragExtra = clamped
                                        }
                                    }
                                )
                                .padding(.top, 4)
                                .transition(.opacity.combined(with: .scale(scale: 0.92)))
                            }
                        }

                        waterfallGrid(availableWidth: geo.size.width)
                            .padding(.leading, (isRegular ? 20 : 12) + leadingSafe)
                            .padding(.trailing, (isRegular ? 20 : 12) + trailingSafe)
                    }
                    .adaptiveScrollBottomPadding(
                        compact: isCustomizing && !removedLibraryItems.isEmpty ? 184 : 124,
                        regular: isCustomizing && !removedLibraryItems.isEmpty ? 116 : 36
                    )
                }
                .scrollDisabled(isCustomizing && isHeaderResizing)
                .background(Color(.systemGroupedBackground))
                .ignoresSafeArea(edges: .top)
                .refreshable {
                    guard !isCustomizing else { return }
                    await app.syncAll(manual: true)
                    await app.loadPortal()
                }

                // Floating Customize Mode Top-Right Action Cluster (Aligned with Android DashboardCoverActions)
                if isCustomizing {
                    VStack(alignment: .trailing, spacing: 10) {
                        Button {
                            saveCustomization(minExtra: minExtra, maxExtra: maxExtra)
                        } label: {
                            Image(systemName: "checkmark")
                                .font(.headline.weight(.bold))
                                .foregroundStyle(.white)
                                .frame(width: 46, height: 46)
                                .background(AppTheme.brand, in: Circle())
                                .shadow(color: AppTheme.brand.opacity(0.32), radius: 8, y: 3)
                        }
                        .accessibilityLabel(L10n.t("保存主页自定义", "Save Home Layout"))

                        customizeCapsuleButton(L10n.t("风景主题", "Themes")) {
                            showLandscapeThemes = true
                        }

                        customizeCapsuleButton(L10n.t("重置预设", "Reset")) {
                            resetCustomizationDraft()
                        }

                        customizeCapsuleButton(L10n.t("取消", "Cancel")) {
                            requestCancelCustomization()
                        }
                    }
                    .buttonStyle(.plain)
                    .padding(.top, topSafe + 10)
                    .padding(.trailing, (isRegular ? 24 : 16) + trailingSafe)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .ignoresSafeArea(edges: .top)
                    .transition(.opacity.combined(with: .scale(scale: 0.9, anchor: .topTrailing)))
                }

                // Floating Component Library Bar when items have been removed
                if isCustomizing && !removedLibraryItems.isEmpty {
                    componentLibraryFloatingBar
                        .padding(.horizontal, 16)
                        .padding(.bottom, 12)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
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
        .sheet(isPresented: $showLandscapeThemes) {
            LandscapeThemeSheet(
                onPickCover: {
                    showLandscapeThemes = false
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                        showPhotoPicker = true
                    }
                }
            )
        }
        .sheet(isPresented: $showComponentLibrary) {
            componentLibrarySheet
        }
        .alert(L10n.t("放弃本次主页修改？", "Discard Home Layout Changes?"), isPresented: $showDiscardCustomizeAlert) {
            Button(L10n.t("继续编辑", "Keep Editing"), role: .cancel) {}
            Button(L10n.t("放弃修改", "Discard"), role: .destructive) {
                discardCustomization()
            }
        } message: {
            Text(L10n.t("未保存的卡片排序、隐藏项与封面高度将还原为上次保存的设置。", "Unsaved card order, hidden items, and header height will revert to your last saved layout."))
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

    private func customizeCapsuleButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.primary)
                .padding(.horizontal, 16)
                .frame(height: 40)
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().strokeBorder(.white.opacity(0.28), lineWidth: 0.8))
                .shadow(color: .black.opacity(0.14), radius: 6, y: 2)
        }
    }

    // MARK: - Adaptive Top Header (Scenic Landscape + Themes + Height Alignment + Component Controls)

    private func heroHeader(
        containerWidth: CGFloat,
        targetHeight: CGFloat,
        topPadding: CGFloat,
        leadingPadding: CGFloat,
        trailingPadding: CGFloat,
        isWideHero: Bool,
        division: AdaptiveDivisionState,
        onEnterCustomize: @escaping () -> Void
    ) -> some View {
        let now = Date()
        let festival = FestivalTheme.current(date: now)
        let vacation = festival == nil && isBreak ? FestivalTheme.vacation(date: now, currentWeek: app.currentWeek, totalWeeks: app.semesterTotalWeeks) : nil
        let plan = app.nextAgenda(now: now)
        let mascotClearance: CGFloat = {
            if isWideHero || !showHeaderCourses { return 24 }
            guard let plan else { return 126 }
            if plan.entries.count > 2 { return 216 }
            if plan.entries.count > 1 { return 190 }
            return 150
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
        // Align upper scenic height with Android: (target - 116).coerceAtLeast(160)
        let upperScenicMinHeight = max(160, targetHeight - 116)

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
                            if !isCustomizing {
                                headerActions(onEnterCustomize: onEnterCustomize)
                            } else {
                                Color.clear.frame(width: 96, height: 40)
                            }
                        }
                        .padding(.top, topPadding)

                        Spacer(minLength: 16)

                        HStack(alignment: .bottom, spacing: foldGap) {
                            if showHeaderGreeting {
                                headerGreetingBlock(greetingSub: greetingSub, festival: festival, now: now, titleSize: 40)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            } else {
                                Spacer(minLength: 0)
                            }

                            if showHeaderCourses {
                                headerCourseBlock(plan: plan)
                                    .frame(maxWidth: min(420, containerWidth * 0.48))
                            }
                        }
                    }
                    .frame(maxWidth: 1240)
                    .frame(maxWidth: .infinity)
                    .frame(minHeight: targetHeight, alignment: .top)
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        // Top Scenic + Greeting section (matches Android's upper Box minHeight = target - 116)
                        VStack(alignment: .leading, spacing: 14) {
                            if app.showsDemoBanner {
                                AppStatusBannerBar(compactPadding: true)
                            }

                            HStack(alignment: .top, spacing: 8) {
                                if showHeaderGreeting {
                                    headerGreetingBlock(greetingSub: greetingSub, festival: festival, now: now, titleSize: 38)
                                } else {
                                    Spacer(minLength: 0)
                                }

                                Spacer(minLength: 8)

                                if !isCustomizing {
                                    headerActions(onEnterCustomize: onEnterCustomize)
                                } else {
                                    Color.clear.frame(width: 92, height: 40)
                                }
                            }

                            Spacer(minLength: 24)
                        }
                        .padding(.top, topPadding)
                        .frame(minHeight: showHeaderCourses ? upperScenicMinHeight : targetHeight, alignment: .top)

                        if showHeaderCourses {
                            headerCourseBlock(plan: plan)
                        }
                    }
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

    private func headerGreetingBlock(greetingSub: String, festival: FestivalInfo?, now: Date, titleSize: CGFloat) -> some View {
        ZStack(alignment: .topTrailing) {
            VStack(alignment: .leading, spacing: 5) {
                Text(greetingSub)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.white.opacity(0.88))
                    .lineLimit(2)
                Text(festival?.label ?? L10n.t("概览", "Overview"))
                    .font(.system(size: titleSize, weight: .bold))
                    .foregroundStyle(.white)
                Text(L10n.headerDate(now))
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.white.opacity(0.86))
            }
            .shadow(color: .black.opacity(0.28), radius: 6, y: 2)
            .padding(isCustomizing ? 10 : 0)
            .background {
                if isCustomizing {
                    RoundedRectangle(cornerRadius: 20, style: .continuous)
                        .fill(.black.opacity(0.16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 20, style: .continuous)
                                .strokeBorder(.white.opacity(0.36), lineWidth: 1)
                        )
                }
            }

            if isCustomizing {
                removeBadgeButton(label: L10n.t("移除顶部概览文字", "Remove Overview Header")) {
                    removeHeaderItem(.greeting)
                }
                .offset(x: 8, y: -8)
            }
        }
        .transition(.opacity.combined(with: .scale(scale: 0.92)))
    }

    private func headerCourseBlock(plan: UpcomingPlan?) -> some View {
        ZStack(alignment: .topTrailing) {
            upcomingCoursePreview(plan: plan)
                .allowsHitTesting(!isCustomizing)
                .overlay {
                    if isCustomizing {
                        RoundedRectangle(cornerRadius: 22, style: .continuous)
                            .strokeBorder(.white.opacity(0.42), lineWidth: 1.2)
                    }
                }

            if isCustomizing {
                removeBadgeButton(label: L10n.t("移除课程表预告", "Remove Schedule Preview")) {
                    removeHeaderItem(.courses)
                }
                .offset(x: 8, y: -8)
            }
        }
        .transition(.opacity.combined(with: .scale(scale: 0.94)))
    }

    private func removeBadgeButton(label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: "minus.circle.fill")
                .font(.system(size: 22, weight: .semibold))
                .symbolRenderingMode(.palette)
                .foregroundStyle(.white, Color.red.opacity(0.92))
                .shadow(color: .black.opacity(0.24), radius: 4, y: 1)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    @ViewBuilder
    private func headerBackground(
        now: Date,
        festival: FestivalInfo?,
        vacation: VacationKind?,
        mascotClearance: CGFloat,
        mascotTrailing: CGFloat
    ) -> some View {
        if app.landscapeTheme == .custom, let cover = app.coverImage {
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
        } else if festival == nil && vacation == nil && app.landscapeTheme.seedHex != nil {
            LandscapeArtView(style: app.landscapeTheme, date: now)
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

    private func headerActions(onEnterCustomize: @escaping () -> Void) -> some View {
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
                    showLandscapeThemes = true
                } label: {
                    Label(L10n.t("风景主题", "Scenic Themes"), systemImage: "mountain.2")
                }

                Button {
                    showPhotoPicker = true
                } label: {
                    Label(app.coverImage == nil ? L10n.t("设置封面", "Set Cover") : L10n.t("更换封面", "Change Cover"), systemImage: "photo")
                }

                if app.coverImage != nil && app.landscapeTheme == .custom {
                    Toggle(isOn: $app.monetEnabled) {
                        Label(L10n.t("莫奈取色", "Dynamic Color"), systemImage: "paintpalette")
                    }
                    Button(role: .destructive) {
                        app.setCoverImage(nil)
                    } label: {
                        Label(L10n.t("恢复默认背景", "Reset Background"), systemImage: "arrow.counterclockwise")
                    }
                }

                Divider()

                Button {
                    onEnterCustomize()
                } label: {
                    Label(L10n.t("自定义主页", "Customize Home"), systemImage: "square.grid.2x2")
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
                app.navigation.selectedTab = .academic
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
            .background(.black.opacity(app.landscapeTheme == .custom && app.coverImage != nil ? 0.30 : 0.16), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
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

    // MARK: - Dynamic Customizable Waterfall Bento Grid

    private func waterfallGrid(availableWidth: CGFloat) -> some View {
        let columnCount = availableWidth >= 960 ? 3 : 2
        let spacing: CGFloat = horizontalSizeClass == .regular ? 14 : 12
        let visibleCards = DashboardCardId.visibleOrder(
            order: activeCardOrder,
            hidden: activeHiddenItems,
            hasLatestNotice: app.notices.first != nil
        )
        let columns: [[DashboardCardId]] = (0..<columnCount).map { col in
            visibleCards.enumerated().compactMap { idx, card in
                idx % columnCount == col ? card : nil
            }
        }

        return HStack(alignment: .top, spacing: spacing) {
            ForEach(0..<columnCount, id: \.self) { col in
                VStack(spacing: spacing) {
                    ForEach(columns[col]) { card in
                        customizableBentoWrapper(card: card)
                    }
                }
                .frame(maxWidth: .infinity)
            }
        }
        .animation(.spring(response: 0.34, dampingFraction: 0.82), value: visibleCards)
        .adaptiveReadableWidth(columnCount == 3 ? 1240 : 960)
    }

    @ViewBuilder
    private func customizableBentoWrapper(card: DashboardCardId) -> some View {
        let cardContent = bentoCardView(for: card)
        if isCustomizing {
            ZStack(alignment: .topTrailing) {
                cardContent
                    .allowsHitTesting(false)
                    .overlay(
                        RoundedRectangle(cornerRadius: AppMetrics.cardRadius, style: .continuous)
                            .strokeBorder(
                                draggingCard == card ? AppTheme.brand : Color.primary.opacity(0.14),
                                lineWidth: draggingCard == card ? 2 : 1
                            )
                    )
                    .scaleEffect(draggingCard == card ? 0.97 : 1.0)
                    .opacity(draggingCard == card ? 0.72 : 1.0)

                removeBadgeButton(label: L10n.isEnglish ? "Remove \(card.title)" : "移除\(card.title)") {
                    removeCard(card)
                }
                .offset(x: 6, y: -6)
            }
            .draggable(card.key) {
                cardContent
                    .frame(width: 170)
                    .opacity(0.92)
                    .onAppear { draggingCard = card }
            }
            .dropDestination(for: String.self) { items, _ in
                draggingCard = nil
                guard let sourceKey = items.first,
                      let sourceCard = DashboardCardId(rawValue: sourceKey),
                      sourceCard != card else { return false }
                withAnimation(.spring(response: 0.32, dampingFraction: 0.82)) {
                    draftCardOrder = DashboardCardId.move(draftCardOrder, from: sourceCard, to: card)
                }
                return true
            } isTargeted: { targeted in
                if targeted, let source = draggingCard, source != card {
                    withAnimation(.spring(response: 0.30, dampingFraction: 0.82)) {
                        draftCardOrder = DashboardCardId.move(draftCardOrder, from: source, to: card)
                    }
                }
            }
        } else {
            cardContent
        }
    }

    @ViewBuilder
    private func bentoCardView(for card: DashboardCardId) -> some View {
        switch card {
        case .gpa: gpaCard
        case .week: weekCard
        case .exam: examCard
        case .portal: portalCard
        case .classroom: classroomCard
        case .credits: creditsCard
        case .teachingProcess: teachingProcessCard
        case .moreTools: moreToolsCard
        case .scores: scoresCard
        case .nekoHub: nekoHubCard
        case .notice:
            if let notice = app.notices.first {
                noticeCard(notice)
            }
        case .campusServices: campusServicesCard
        }
    }

    // MARK: - Component Library Bar & Sheet (Aligned with Android DashboardComponentLibrarySheet)

    private var componentLibraryFloatingBar: some View {
        Button {
            showComponentLibrary = true
        } label: {
            HStack(spacing: 10) {
                Text(L10n.t("组件库", "Components"))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.primary)
                Text("\(removedLibraryItems.count)")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 2)
                    .background(AppTheme.brand, in: Capsule())
                Spacer()
                Text(L10n.t("点击展开恢复", "Tap to restore"))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Image(systemName: "chevron.up")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 14)
            .background(.regularMaterial, in: Capsule())
            .overlay(Capsule().strokeBorder(.white.opacity(0.24), lineWidth: 0.8))
            .shadow(color: .black.opacity(0.16), radius: 12, y: 4)
        }
        .buttonStyle(.plain)
        .frame(maxWidth: 520)
    }

    private var componentLibrarySheet: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(L10n.t("轻点已移除的组件即可恢复到概览页", "Tap a removed component to restore it to Overview"))
                        .font(.caption)
                        .foregroundStyle(.secondary)

                    ForEach(removedLibraryItems) { item in
                        Button {
                            restoreLibraryItem(item)
                        } label: {
                            switch item {
                            case .header(let headerId):
                                HStack(spacing: 12) {
                                    IconTile(
                                        systemImage: headerId == .greeting ? "textformat" : "calendar.badge.clock",
                                        tint: AppTheme.brand,
                                        size: 40
                                    )
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(headerId.label)
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(.primary)
                                        Text(L10n.t("恢复到顶部风景区域", "Restore to top scenic header"))
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                    Label(L10n.t("恢复", "Restore"), systemImage: "plus.circle.fill")
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(AppTheme.brand)
                                }
                                .padding(14)
                                .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                            case .card(let cardId):
                                ZStack(alignment: .topTrailing) {
                                    bentoCardView(for: cardId)
                                        .allowsHitTesting(false)
                                    Label(L10n.t("添加", "Add"), systemImage: "plus.circle.fill")
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(.white)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 5)
                                        .background(AppTheme.brand, in: Capsule())
                                        .padding(10)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding()
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle(L10n.t("组件库", "Component Library"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("完成", "Done")) { showComponentLibrary = false }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
    }

    // MARK: - Individual Bento Cards

    private var gpaCard: some View {
        Button {
            app.academicInitializedForStudent = app.studentId.isEmpty ? "default" : app.studentId
            app.academicSegment = 0
            app.navigation.selectedTab = .academic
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
            app.navigation.selectedTab = .academic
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
                            if let overlap = ExamRoomReminder.overlap(app.exams, updated: app.examScheduleCheckedAt, failed: app.syncBannerIsError, now: Date()) {
                                Label(overlap.label, systemImage: "calendar.badge.exclamationmark")
                                    .font(.caption).foregroundStyle(.primary).fixedSize(horizontal: false, vertical: true)
                            } else if ExamRoomReminder.needed(app.exams, updated: app.examScheduleCheckedAt, failed: app.syncBannerIsError, now: Date()) {
                                Label(L10n.t("有场考试还没写考场，出发前再核对。", "An exam room is not listed yet — double-check before leaving."), systemImage: "location.magnifyingglass")
                                    .font(.caption).foregroundStyle(.primary).fixedSize(horizontal: false, vertical: true)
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
            app.navigation.selectedTab = .academic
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

// MARK: - Header Height Resize Handle (Aligned with Android DashboardHeaderResizeHandle)

private struct DashboardHeaderResizeHandleView: View {
    let atMinBound: Bool
    let atMaxBound: Bool
    @Binding var isDragging: Bool
    let onDragStart: () -> Void
    let onDragTranslation: (CGFloat) -> Void
    let onDragEnd: () -> Void

    @GestureState private var gestureActive = false
    @State private var lastTranslationY: CGFloat = 0
    @State private var lastBoundHit: Int? = nil

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "chevron.up")
                .font(.system(size: 10, weight: .bold))
                .foregroundStyle(isDragging ? AppTheme.brand : .secondary)
                .opacity(atMinBound ? 0.28 : 0.85)

            Capsule()
                .fill(isDragging ? AppTheme.brand : Color.secondary.opacity(0.62))
                .frame(width: isDragging ? 34 : 26, height: isDragging ? 4.5 : 3.8)

            Image(systemName: "chevron.down")
                .font(.system(size: 10, weight: .bold))
                .foregroundStyle(isDragging ? AppTheme.brand : .secondary)
                .opacity(atMaxBound ? 0.28 : 0.85)
        }
        .padding(.horizontal, isDragging ? 14 : 11)
        .frame(height: isDragging ? 26 : 22)
        .background(
            isDragging ? AppTheme.brand.opacity(0.18) : Color(.secondarySystemGroupedBackground),
            in: Capsule()
        )
        .overlay(
            Capsule()
                .strokeBorder(isDragging ? AppTheme.brand.opacity(0.55) : Color.secondary.opacity(0.28), lineWidth: 1)
        )
        .scaleEffect(isDragging ? 1.06 : 1.0)
        .frame(width: 148, height: 34)
        .contentShape(Rectangle())
        .highPriorityGesture(
            DragGesture(minimumDistance: 0, coordinateSpace: .global)
                .updating($gestureActive) { _, state, _ in
                    state = true
                }
                .onChanged { value in
                    if !isDragging {
                        isDragging = true
                        lastTranslationY = 0
                        lastBoundHit = nil
                        UIImpactFeedbackGenerator(style: .light).impactOccurred()
                        onDragStart()
                    }
                    let delta = value.translation.height - lastTranslationY
                    lastTranslationY = value.translation.height
                    onDragTranslation(value.translation.height)
                    if delta != 0 {
                        let hit: Int? = (atMinBound && delta < 0) ? -1 : ((atMaxBound && delta > 0) ? 1 : nil)
                        if let hit, hit != lastBoundHit {
                            lastBoundHit = hit
                            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                        } else if hit == nil {
                            lastBoundHit = nil
                        }
                    }
                }
                .onEnded { _ in
                    finishDrag()
                }
        )
        .onChange(of: gestureActive) { _, active in
            // 兜底处理：若手势被系统取消（未触发 onEnded），自动结束拖拽并落位
            if !active && isDragging {
                finishDrag()
            }
        }
        .animation(.spring(response: 0.28, dampingFraction: 0.72), value: isDragging)
        .accessibilityLabel(L10n.t("拖动调整顶部风景高度", "Drag to resize scenic header height"))
    }

    private func finishDrag() {
        isDragging = false
        lastTranslationY = 0
        lastBoundHit = nil
        onDragEnd()
    }
}

// MARK: - Scenic Landscape Theme Picker Sheet (Aligned with Android LandscapeThemeSheet)

private struct LandscapeThemeSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    let onPickCover: () -> Void

    private var columns: [GridItem] {
        Array(repeating: GridItem(.flexible(), spacing: 12), count: horizontalSizeClass == .regular ? 4 : 2)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // 1. Custom Cover Card (first, matching Android)
                    let customActive = app.landscapeTheme == .custom && app.coverImage != nil
                    VStack(spacing: 0) {
                        ZStack(alignment: .topTrailing) {
                            Group {
                                if let cover = app.coverImage {
                                    Image(uiImage: cover)
                                        .resizable()
                                        .scaledToFill()
                                } else {
                                    VStack(spacing: 6) {
                                        Image(systemName: "photo.badge.plus")
                                            .font(.title2)
                                            .foregroundStyle(AppTheme.brand)
                                        Text(L10n.t("选择相册图片作为概览封面", "Choose a photo for the Overview cover"))
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                                    .background(Color(.tertiarySystemGroupedBackground))
                                }
                            }
                            .frame(height: 108)
                            .frame(maxWidth: .infinity)
                            .clipped()

                            if customActive {
                                Image(systemName: "checkmark.circle.fill")
                                    .font(.title3)
                                    .symbolRenderingMode(.palette)
                                    .foregroundStyle(.white, AppTheme.brand)
                                    .padding(10)
                            }
                        }
                        .contentShape(Rectangle())
                        .onTapGesture {
                            if app.coverImage != nil {
                                app.setLandscapeTheme(.custom)
                            } else {
                                onPickCover()
                            }
                        }

                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(LandscapeTheme.custom.label)
                                    .font(.subheadline.weight(.semibold))
                                Text(app.coverImage != nil ? L10n.t("已设置自定义图片封面", "Custom photo cover active") : L10n.t("点击选择图片", "Tap to choose photo"))
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            Button(app.coverImage != nil ? L10n.t("更换封面", "Change") : L10n.t("设置封面", "Set Cover")) {
                                onPickCover()
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(AppTheme.brand)
                            .controlSize(.small)
                        }
                        .padding(12)
                    }
                    .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                            .strokeBorder(customActive ? AppTheme.brand : Color.secondary.opacity(0.22), lineWidth: customActive ? 2 : 1)
                    )

                    // 2. Preset Scenic Landscapes
                    Text(L10n.t("预设风景", "Preset Landscapes"))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.secondary)

                    LazyVGrid(columns: columns, spacing: 12) {
                        ForEach(LandscapeTheme.presets) { theme in
                            let selected = app.landscapeTheme == theme
                            Button {
                                app.setLandscapeTheme(theme)
                            } label: {
                                VStack(spacing: 0) {
                                    ZStack(alignment: .topTrailing) {
                                        Group {
                                            if theme == .auto {
                                                ScenicLandscapeView(date: Date(), isDark: false, mascotBottomPadding: 0)
                                            } else {
                                                LandscapeArtView(style: theme, darknessOverride: 0.12, dayOverride: 0.72)
                                            }
                                        }
                                        .frame(height: 92)
                                        .clipped()

                                        if selected {
                                            Image(systemName: "checkmark.circle.fill")
                                                .font(.headline)
                                                .symbolRenderingMode(.palette)
                                                .foregroundStyle(.white, AppTheme.brand)
                                                .padding(8)
                                        }
                                    }

                                    HStack {
                                        Text(theme.label)
                                            .font(.subheadline.weight(selected ? .semibold : .medium))
                                            .foregroundStyle(.primary)
                                        Spacer()
                                        if theme == .auto {
                                            Text(L10n.t("随时间变化", "Dynamic"))
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                        }
                                    }
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 8)
                                }
                                .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                                        .strokeBorder(selected ? AppTheme.brand : Color.secondary.opacity(0.20), lineWidth: selected ? 2 : 1)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding()
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle(L10n.t("风景主题", "Scenic Themes"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("完成", "Done")) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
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
