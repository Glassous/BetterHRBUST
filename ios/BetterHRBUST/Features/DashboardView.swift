import PhotosUI
import SwiftUI
import UIKit

struct DashboardView: View {
    @EnvironmentObject var app: AppState
    @State private var customizing = false
    @State private var showLibrary = false
    @State private var pickerItem: PhotosPickerItem?
    @State private var showExitConfirm = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                header
                coursePreview
                ForEach(visibleCards, id: \.self) { id in
                    cardView(id)
                        .overlay(alignment: .topTrailing) {
                            if customizing {
                                Button {
                                    app.hiddenCards.insert(id)
                                } label: {
                                    Image(systemName: "minus.circle.fill").foregroundStyle(.red)
                                }
                                .padding(8)
                            }
                        }
                        .onDrag { NSItemProvider(object: id as NSString) }
                        .onDrop(of: [.text], delegate: CardDropDelegate(item: id, order: $app.dashboardOrder))
                }
            }
            .padding()
            .padding(.bottom, 140)
        }
        .refreshable { await app.syncAll(manual: true) }
        .safeAreaInset(edge: .bottom, spacing: 0) { Color.clear.frame(height: 96) }
        .navigationTitle("概览")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    PhotosPicker("设置封面", selection: $pickerItem, matching: .images)
                    Toggle("莫奈取色", isOn: $app.monetEnabled)
                    Button(customizing ? "完成自定义" : "自定义主页") {
                        if customizing { app.persistPreferences() }
                        customizing.toggle()
                    }
                    Button("同步教务数据") { Task { await app.syncAll(manual: true) } }
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
            }
        }
        .sheet(isPresented: $showLibrary) {
            NavigationStack {
                List(DashboardCardID.defaultOrder.filter { app.hiddenCards.contains($0) }, id: \.self) { id in
                    Button(DashboardCardID.title(id)) {
                        app.hiddenCards.remove(id)
                    }
                }
                .navigationTitle("组件库")
            }
        }
        .onChange(of: pickerItem) { _, item in
            Task {
                if let data = try? await item?.loadTransferable(type: Data.self), let image = UIImage(data: data) {
                    app.coverImage = image
                    app.coverSeed = averageColor(image)
                }
            }
        }
        .safeAreaInset(edge: .bottom) {
            if customizing {
                HStack {
                    Button("组件库") { showLibrary = true }
                    Spacer()
                    Button("完成") {
                        customizing = false
                        app.persistPreferences()
                    }
                }
                .padding()
                .background(.bar)
            }
        }
    }

    private var visibleCards: [String] {
        app.dashboardOrder.filter { !app.hiddenCards.contains($0) && ($0 != "notice_bento" || !app.notices.isEmpty) }
    }

    private static let headerDate: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "yyyy年M月d日 a h:mm"
        return formatter
    }()

    private var header: some View {
        ZStack(alignment: .bottomLeading) {
            Group {
                if let cover = app.coverImage {
                    Image(uiImage: cover).resizable().scaledToFill()
                } else {
                    LinearGradient(colors: [app.coverSeed, AppTheme.brand.opacity(0.6)], startPoint: .topLeading, endPoint: .bottomTrailing)
                }
            }
            .frame(height: 168)
            .clipped()
            VStack(alignment: .leading, spacing: 4) {
                Text(FestivalTheme.current()?.title ?? "概览").font(.caption.weight(.semibold)).foregroundStyle(.white.opacity(0.9))
                Text("\(TimetableLogic.greeting())，\(app.realName.isEmpty ? "同学" : app.realName)")
                    .font(.title.bold())
                    .foregroundStyle(.white)
                Text(Self.headerDate.string(from: Date())).foregroundStyle(.white.opacity(0.85))
                if let festival = FestivalTheme.current() {
                    Text(festival.subtitle).foregroundStyle(.white)
                }
            }
            .padding()
        }
        .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
    }

    private var coursePreview: some View {
        let today = Calendar.current.component(.weekday, from: Date())
        let day = today == 1 ? 7 : today - 1
        let cells = app.effectiveCells(week: app.currentWeek).filter { $0.day == day && !$0.isCancelled && !$0.isMovedOut }
        return GlassCard {
            VStack(alignment: .leading, spacing: 8) {
                Text("课程表预告").font(.headline)
                if cells.isEmpty {
                    Text("今日课程已全部结束").foregroundStyle(.secondary)
                } else {
                    ForEach(cells.prefix(3)) { cell in
                        HStack {
                            Text(cell.courseName).font(.subheadline.weight(.semibold))
                            Spacer()
                            Text(cell.location.isEmpty ? "地点待定" : cell.location).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    Text("还有 \(cells.count) 节课程 · 点击查看完整课表").font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .onTapGesture { app.selectedTab = .timetable }
    }

    @ViewBuilder
    private func cardView(_ id: String) -> some View {
        switch id {
        case "gpa_bento":
            metricCard(title: "GPA", value: String(format: "%.2f", app.stats.gpa), subtitle: "必修课平均学分绩点") {
                app.selectedTab = .academic
                app.academicSegment = 0
            }
        case "week_bento":
            metricCard(title: "本学期共 19 教学周", value: "第 \(app.currentWeek) 周", subtitle: "查看课表") {
                app.selectedTab = .timetable
            }
        case "exam_bento":
            metricCard(title: "近期考试", value: app.upcomingExams.first?.courseName ?? "暂无待考", subtitle: app.upcomingExams.first.map { "\($0.countdownDays) 天后" } ?? "可在学业页查看") {
                app.selectedTab = .academic
                app.academicSegment = 1
            }
        case "portal_bento":
            linkCard("教务动态", "公告、新闻与教学成果，免登录可查看") { app.openSecondary(.portalNews) }
        case "classroom_bento":
            linkCard("空教室", "查找当前空闲自习室") { app.openSecondary(.classrooms) }
        case "credits_bento":
            metricCard(title: "培养方案学分", value: "\(Int(app.credits.earnedTotal))/\(Int(app.credits.requiredTotal))", subtitle: "已获得 / 方案要求") {
                app.openSecondary(.program)
            }
        case "teaching_process_bento":
            linkCard("教学进程", "校历周次与学期安排") { app.openSecondary(.teachingProcess) }
        case "more_tools_bento":
            GlassCard {
                VStack(alignment: .leading, spacing: 10) {
                    Text("教务工具").font(.headline)
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                        toolButton("课程名录") { app.openSecondary(.courses) }
                        toolButton("教学评价") { app.openSecondary(.evaluation) }
                        toolButton("资料查找") { app.openSecondary(.resources) }
                        toolButton("课程库") { app.openSecondary(.courseLibrary) }
                    }
                }
            }
        case "scores_bento":
            linkCard("成绩单", "GPA、学分与成绩明细") {
                app.selectedTab = .academic
                app.academicSegment = 0
            }
        case "nekohub_bento":
            linkCard("NekoHub", "学习资料共享平台") { app.openSecondary(.nekoHub) }
        case "notice_bento":
            linkCard(app.notices.first?.title ?? "最新教务公告", app.notices.first?.content ?? "") {}
        case "campus_services_bento":
            linkCard("校园服务", "学校官网、网上办事大厅、教师主页与图书馆") { app.openSecondary(.campusServices) }
        default:
            EmptyView()
        }
    }

    private func metricCard(title: String, value: String, subtitle: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            GlassCard {
                VStack(alignment: .leading, spacing: 6) {
                    Text(title).font(.subheadline).foregroundStyle(.secondary)
                    Text(value).font(.title.bold())
                    Text(subtitle).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .buttonStyle(.plain)
    }

    private func linkCard(_ title: String, _ subtitle: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            GlassCard {
                VStack(alignment: .leading, spacing: 6) {
                    Text(title).font(.headline)
                    Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(2)
                }
            }
        }
        .buttonStyle(.plain)
    }

    private func toolButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(title, action: action)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(Color(.tertiarySystemBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func averageColor(_ image: UIImage) -> Color {
        guard let cg = image.cgImage else { return AppTheme.brand }
        let width = 8, height = 8
        var data = [UInt8](repeating: 0, count: width * height * 4)
        let ctx = CGContext(data: &data, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        ctx?.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        var r = 0, g = 0, b = 0
        for i in stride(from: 0, to: data.count, by: 4) {
            r += Int(data[i]); g += Int(data[i + 1]); b += Int(data[i + 2])
        }
        let count = width * height
        return Color(red: Double(r / count) / 255, green: Double(g / count) / 255, blue: Double(b / count) / 255)
    }
}

struct CardDropDelegate: DropDelegate {
    let item: String
    @Binding var order: [String]
    func performDrop(info: DropInfo) -> Bool { true }
    func dropEntered(info: DropInfo) {
        guard let provider = info.itemProviders(for: [.text]).first else { return }
        provider.loadItem(forTypeIdentifier: "public.text", options: nil) { data, _ in
            let from = (data as? Data).flatMap { String(data: $0, encoding: .utf8) } ?? ""
            DispatchQueue.main.async {
                guard let fromIdx = order.firstIndex(of: from), let toIdx = order.firstIndex(of: item), fromIdx != toIdx else { return }
                let moved = order.remove(at: fromIdx)
                order.insert(moved, at: toIdx)
            }
        }
    }
}
