import Foundation
@main struct CourseMaterialChecks {
    struct Fixture:Decodable {struct Article:Decodable{let title:String,url:String,attachments:[String]};struct Case:Decodable{let id:String,name:String,paths:[String]};let articles:[Article],cases:[Case],communityName:String}
    static func main() throws {
        let f=try JSONDecoder().decode(Fixture.self,from:Data(contentsOf:URL(fileURLWithPath:"shared/parity/scenarios/course-material-links.json")))
        let source=f.articles.map{a in ResourceItem(title:a.title,category:"资料",href:a.url,date:nil,attachments:a.attachments.map{ResourceAttachment(name:$0,href:"")})}
        for c in f.cases {let paths=CourseMaterialLinks.school(source,code:c.id,name:c.name).map{URL(string:$0.href)!.lastPathComponent};precondition(paths==c.paths,c.name)}
        let links=CourseMaterialLinks.community(" "+f.communityName+" ")
        precondition(links.count==4 && CourseMaterialLinks.community(" ").isEmpty)
        for (index,link) in links.enumerated() {
            let parts=URLComponents(url:link.url,resolvingAgainstBaseURL:false)!
            precondition(parts.host=="hrbustnekohub.vodyanitsa.top" && parts.scheme=="https" && parts.query==nil)
            // Parse the fragment as the community site's own query string, keeping encoded '&' inside course names.
            let fragment=parts.percentEncodedFragment!
            precondition(fragment.hasPrefix("/?"))
            let q=URLComponents(string:"https://example.invalid/?"+fragment.dropFirst(2))!.queryItems!
            precondition(q.first(where:{$0.name=="course"})?.value==f.communityName && q.count==(index<3 ? 2 : 1))
            if index<3 {precondition(q.first(where:{$0.name=="tag"})?.value==link.label)}
        }
        print("\(f.cases.count) course-matching cases; four public link actions passed")
    }
}
