import Foundation

#if canImport(FoundationNetworking)
  import FoundationNetworking
#endif

struct FeedbackDraft: Encodable, Sendable {
  let content: String
  let contact: String
  let signature: String
  let anonymous: Bool

  init(content: String, contact: String, signature: String, anonymous: Bool) {
    self.content = content.trimmingCharacters(in: .whitespacesAndNewlines)
    self.contact = contact.trimmingCharacters(in: .whitespacesAndNewlines)
    self.signature = anonymous ? "" : signature.trimmingCharacters(in: .whitespacesAndNewlines)
    self.anonymous = anonymous
  }
  var validationError: String? {
    guard (5...2000).contains(content.unicodeScalars.count) else { return L10n.t("反馈正文需在 5–2000 字之间", "Feedback content must be between 5 and 2,000 characters.") }
    guard contact.unicodeScalars.count <= 128 else { return L10n.t("联系方式不能超过 128 字符", "Contact info cannot exceed 128 characters.") }
    guard signature.unicodeScalars.count <= 64 else { return L10n.t("署名不能超过 64 字符", "Name cannot exceed 64 characters.") }
    if !anonymous && signature.isEmpty { return L10n.t("填写署名，或关闭实名发布", "Enter your name or turn off non-anonymous posting.") }
    return nil
  }
  var accompanyingFields: String {
    switch (!signature.isEmpty, !contact.isEmpty) {
    case (true, true): return L10n.t("附有署名和联系方式", "Includes name and contact info")
    case (true, false): return L10n.t("附有署名，未留联系方式", "Includes name; no contact info")
    case (false, true): return L10n.t("未署名，附有联系方式", "Anonymous; includes contact info")
    case (false, false): return L10n.t("仅发送正文", "Content only")
    }
  }
}

struct FeedbackReceipt: Equatable, Sendable {
  let id: String
  let receivedAt: Date
}
struct FeedbackSubmissionError: LocalizedError {
  let message: String
  var errorDescription: String? { message }
  static var unconfirmed: Self { Self(message: L10n.t("未能确认反馈是否收到，已保留填写内容。", "Could not confirm receipt. Your draft has been kept.")) }
}

private final class FeedbackRedirectDelegate: NSObject, URLSessionTaskDelegate, @unchecked Sendable
{
  func urlSession(
    _ session: URLSession, task: URLSessionTask,
    willPerformHTTPRedirection response: HTTPURLResponse,
    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void
  ) {
    completionHandler(nil)
  }
}

enum FeedbackSubmission {
  private struct Envelope: Decodable {
    struct Received: Decodable {
      let id: String?
      let createdAt: String?
    }
    let code: Int
    let message: String?
    let data: Received?
  }
  private static let endpoint = URL(string: "https://bthadmin.vodyanitsa.top/api/feedback")!
  // Foundation can normalize February 31 when parsing a complete timestamp.
  // Check the civil day written by the server before applying the time-zone offset.
  private static func validLocalDate(in text: String) -> Bool {
    let fields = String(text.prefix(10)).split(separator: "-", omittingEmptySubsequences: false)
    guard fields.count == 3, fields[0].count == 4, fields[1].count == 2, fields[2].count == 2,
      let y = Int(fields[0]), let m = Int(fields[1]), let d = Int(fields[2]), y >= 1
    else { return false }
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(secondsFromGMT: 0)!
    let components = DateComponents(year: y, month: m, day: d)
    guard let date = calendar.date(from: components) else { return false }
    let checked = calendar.dateComponents([.year, .month, .day], from: date)
    return checked.year == y && checked.month == m && checked.day == d
  }

  static func submit(
    _ draft: FeedbackDraft, to url: URL? = nil, configuration: URLSessionConfiguration = .ephemeral
  ) async throws -> FeedbackReceipt {
    if let error = draft.validationError { throw FeedbackSubmissionError(message: error) }
    configuration.httpCookieStorage = nil
    configuration.httpShouldSetCookies = false
    configuration.urlCredentialStorage = nil
    configuration.urlCache = nil
    configuration.timeoutIntervalForRequest = 20
    let session = URLSession(
      configuration: configuration, delegate: FeedbackRedirectDelegate(), delegateQueue: nil)
    defer { session.finishTasksAndInvalidate() }
    var request = URLRequest(url: url ?? endpoint)
    request.httpMethod = "POST"
    request.httpShouldHandleCookies = false
    request.setValue("application/json", forHTTPHeaderField: "Content-Type")
    request.httpBody = try JSONEncoder().encode(draft)
    let response: URLResponse
    let data: Data
    do { (data, response) = try await session.data(for: request) } catch {
      throw FeedbackSubmissionError.unconfirmed
    }
    guard let http = response as? HTTPURLResponse,
      let envelope = try? JSONDecoder().decode(Envelope.self, from: data)
    else { throw FeedbackSubmissionError.unconfirmed }
    if envelope.code != 0 {
      let reason = envelope.message?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
      throw FeedbackSubmissionError(message: reason.isEmpty ? L10n.t("服务端拒绝了这条反馈。", "The server rejected this feedback.") : reason)
    }
    guard (200..<300).contains(http.statusCode), let receipt = envelope.data,
      let id = receipt.id?.trimmingCharacters(in: .whitespacesAndNewlines), !id.isEmpty,
      let str = receipt.createdAt, validLocalDate(in: str)
    else { throw FeedbackSubmissionError.unconfirmed }
    let formatter = ISO8601DateFormatter()
    formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    guard let at = formatter.date(from: str) ?? ISO8601DateFormatter().date(from: str) else {
      throw FeedbackSubmissionError.unconfirmed
    }
    return FeedbackReceipt(id: id, receivedAt: at)
  }
}
