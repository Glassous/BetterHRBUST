import Foundation

@main struct ProfileStatusParity {
    struct ParserCase: Decodable {
        let name: String
        let html: String
        let status: String
    }
    struct CacheCase: Decodable {
        let name: String
        let status: String
    }
    struct Fixture: Decodable {
        let parser: [ParserCase]
        let cache: [CacheCase]
    }
    static func main() throws {
        let raw = try Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[1]))
        let fixture = try JSONDecoder().decode(Fixture.self, from: raw)
        var failures = 0
        var checks = 0
        func expect(_ ok: Bool, _ name: String) {
            checks += 1
            if !ok { failures += 1; print("FAIL \(name)") }
        }
        for test in fixture.parser {
            let p = AcademicParsers.parsePersonalInfo(test.html)
            let expected = test.status.isEmpty ? nil : test.status
            expect(p.verifiedStatus == expected && p.statusKnown == !test.status.isEmpty, test.name)
            let restored = try JSONDecoder().decode(PersonalInfo.self, from: JSONEncoder().encode(p))
            expect(restored.verifiedStatus == expected, "\(test.name) Codable round trip")
        }
        let object = try JSONSerialization.jsonObject(with: raw) as! [String: Any]
        let rows = object["cache"] as! [[String: Any]]
        let template = try JSONSerialization.jsonObject(with: JSONEncoder().encode(PersonalInfo(studentNumber: "synthetic"))) as! [String: Any]
        for (test, row) in zip(fixture.cache, rows) {
            var legacy = template
            for (key, value) in row["profile"] as! [String: Any] { legacy[key] = value }
            let data = try JSONSerialization.data(withJSONObject: legacy)
            let restored = try? JSONDecoder().decode(PersonalInfo.self, from: data)
            let expected = test.status.isEmpty ? nil : test.status
            expect(restored?.verifiedStatus == expected, test.name)
            if !["string-provenance", "numeric-provenance", "numeric-status"].contains(test.name) {
                expect(restored?.studentNumber == "synthetic", "\(test.name) preserved profile identity")
            }
        }
        let actual = try String(contentsOfFile: CommandLine.arguments[2], encoding: .utf8)
        let profile = AcademicParsers.parsePersonalInfo(actual)
        expect(!profile.studentNumber.isEmpty && profile.verifiedStatus == nil, "repository's existing profile fixture")
        expect(PersonalInfo().verifiedStatus == nil, "new empty profile")
        print("SwiftSoup actual parser / Codable status checks=\(checks) failures=\(failures)")
        if failures > 0 { exit(1) }
    }
}
