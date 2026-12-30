// swiftc ios/BetterHRBUST/Core/{Models,GpaCalculator}.swift ios/Tests/ResourceAttachmentChecks.swift -o /tmp/resource-check
import Foundation
@main struct ResourceAttachmentChecks {
 static func main() throws {
    let catalog = try JSONDecoder().decode(ResourceCatalog.self, from: Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[1])))
    let query = " 政教发［２０１８］ 15号附件2 "
    let hits = ResourceCatalogSearch.results(catalog.items, query: query, category: "教学管理")
    precondition(hits.count == 1 && hits[0].attachments?.count == 1)
    let file = hits[0].attachments![0]
    let original = catalog.items.first { $0.href == hits[0].href }!
    precondition(file.name == "政教发[2018] 15号附件2" && original.attachments!.contains(file))
    precondition(ResourceCatalogSearch.results(catalog.items, query: query, category:"学籍管理").isEmpty)
    precondition(ResourceCatalogSearch.results([original], query: original.title, category: nil).first?.attachments == original.attachments)
    precondition(ResourceCatalogSearch.results([original], query: " ", category: nil).first?.attachments == original.attachments)
    precondition(ResourceCatalogSearch.results([original], query: file.href, category: nil).isEmpty)
    print("iOS: exact article and attachment, category filter, title/blank restore, no URL matching passed")
 }
}
