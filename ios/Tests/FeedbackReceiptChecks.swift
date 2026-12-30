import Foundation

#if canImport(FoundationNetworking)
  import FoundationNetworking
#endif
// Run against the local mock in tools/test-ios-feedback-receipt.mjs.
@main struct FeedbackReceiptChecks {
  static func main() async throws {
    let site = URL(string: CommandLine.arguments[1])!
    precondition(site.host == "127.0.0.1")
    let draft = FeedbackDraft(
      content: "  本机模拟反馈测试  ", contact: "示例联系渠道", signature: "匿名时不发", anonymous: true)
    precondition(draft.accompanyingFields == "未署名，附有联系方式")
    precondition(draft.signature == "" && draft.content == "本机模拟反馈测试")
    precondition(
      FeedbackDraft(content: "很短", contact: "", signature: "", anonymous: true).validationError
        != nil)
    let cfg = URLSessionConfiguration.ephemeral
    let jar = HTTPCookieStorage.shared
    let cookie = HTTPCookie(properties: [
      .name: "test-cookie", .value: "local-only", .domain: "127.0.0.1", .path: "/",
    ])!
    jar.setCookie(cookie)
    cfg.httpCookieStorage = jar
    defer { jar.deleteCookie(cookie) }
    let ok = try await FeedbackSubmission.submit(
      draft, to: site.appendingPathComponent("valid"), configuration: cfg)
    precondition(ok.id == "sample-receipt")
    let named = FeedbackDraft(content: "本机模拟实名", contact: "", signature: "示例署名", anonymous: false)
    precondition(named.accompanyingFields == "附有署名，未留联系方式")
    _ = try await FeedbackSubmission.submit(named, to: site.appendingPathComponent("named"))
    for route in [
      "500", "html", "missing-id", "missing-time", "bad-time", "impossible-date", "redirect",
      "dropped", "rejected",
    ] {
      do {
        _ = try await FeedbackSubmission.submit(draft, to: site.appendingPathComponent(route))
        fatalError("unexpected receipt for \(route)")
      } catch let err as FeedbackSubmissionError {
        let expected = route == "rejected" ? "示例：正文太短" : FeedbackSubmissionError.unconfirmed.message
        precondition(err.message == expected, "unexpected message on \(route): \(err.message)")
      }
    }
    print(
      "iOS: valid receipt, optional fields, HTTP error, HTML, missing ID/time, invalid date, redirect, lost response and explicit rejection passed"
    )
  }
}
