import Foundation

@main
struct AssistantReplyChecks {
    static func main() throws {
        var live = AssistantReply()
        try live.consume(": keep-alive")
        try live.consume(#"data: {"choices":[{"delta":{"role":"assistant"}}]}"#)
        try live.consume(#"data: {"choices":[{"delta":{"reasoning_content":"private"}}]}"#)
        precondition(live.text.isEmpty)
        try live.consume(###"data: {"choices":[{"delta":{"content":"## 课"}}]}"###)
        precondition(live.text == "## 课" && !live.done)
        try live.consume(#"data:{"choices":[{"delta":{"content":"表\n- 第一节"}}]}"#)
        try live.consume("data: [DONE]")
        let answer = try live.finish()
        precondition(AssistantBlock.parse(answer) == [.heading(2,"课表"),.item("•","第一节")])

        var json = AssistantReply()
        try json.consume(#"{"choices":["#)
        try json.consume(#"{"message":{"content":"非流式回复"}}]}"#)
        let plain = try json.finish()
        precondition(plain == "非流式回复")

        var truncated = AssistantReply()
        try truncated.consume(#"data: {"choices":[{"delta":{"content":"part"}}]}"#)
        do { _ = try truncated.finish(); fatalError("premature EOF") }
        catch AssistantReply.Failure.interrupted { precondition(truncated.text == "part") }
        try truncated.consume(#"data: {"choices":[{"delta":{},"finish_reason":"stop"}]}"#)
        precondition(truncated.done)

        var failure = AssistantReply()
        do { try failure.consume(#"data: {"error":{"message":"failure"}}"#); fatalError("API failure") }
        catch AssistantReply.Failure.provider {}
        precondition(AssistantBlock.parse("1. **重点**\n> 引用\n---\n```swift\n  let x = 1") ==
            [.item("1.","**重点**"), .quote("引用"), .divider, .code("swift","  let x = 1")])
        precondition(AssistantBlock.parse("|课程|教室|\r\n|:---|---:|\r\n|数学|101|") ==
            [.table([["课程","教室"],["数学","101"]])])
        print("PASS assistant stream, JSON fallback, interruption, errors and Markdown blocks")
    }
}
