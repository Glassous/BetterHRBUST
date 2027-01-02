import SwiftUI
import UIKit

/// Write a private, short-lived file only after the user chooses to share.
struct CalendarShareButton<Content: View>: View {
    let filename: String
    let build: () -> ICalendar.Result
    @ViewBuilder let label: () -> Content

    @State private var shareFile: CalendarFile?
    @State private var failure = false

    var body: some View {
        Button {
            let result = build()
            guard result.exported > 0 else { return }
            let directory = FileManager.default.temporaryDirectory
                .appendingPathComponent("BetterHRBUST-calendar-\(UUID().uuidString)", isDirectory: true)
            do {
                try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
                let url = directory.appendingPathComponent(filename)
                try Data(result.calendar.utf8).write(to: url, options: .atomic)
                shareFile = CalendarFile(url: url)
            } catch {
                try? FileManager.default.removeItem(at: directory)
                failure = true
            }
        } label: {
            label()
        }
        .sheet(item: $shareFile) { file in
            CalendarActivity(file: file)
        }
        .alert(L10n.t("未能导出日历文件", "Failed to Export Calendar"), isPresented: $failure) {
            Button(L10n.t("确定", "OK"), role: .cancel) {}
        }
    }
}

private final class CalendarFile: Identifiable {
    let url: URL
    init(url: URL) { self.url = url }

    func remove() { try? FileManager.default.removeItem(at: url.deletingLastPathComponent()) }

    // A parent sheet can also disappear without completing an activity.
    deinit { remove() }
}

private struct CalendarActivity: UIViewControllerRepresentable {
    let file: CalendarFile

    func makeUIViewController(context: Context) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: [file.url], applicationActivities: nil)
        controller.completionWithItemsHandler = { _, _, _, _ in
            file.remove()
        }
        return controller
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
