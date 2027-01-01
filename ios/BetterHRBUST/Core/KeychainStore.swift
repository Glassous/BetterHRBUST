import CryptoKit
import Foundation
import Security

enum KeychainStore {
    private static let service = "com.glassous.betterhrbust.ios"

    static func set(_ value: String, account: String) {
        let data = Data(value.utf8)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        let changes = [kSecValueData as String: data]
        let status = SecItemUpdate(query as CFDictionary, changes as CFDictionary)
        guard status == errSecItemNotFound else { return }
        var add = query
        add[kSecValueData as String] = data
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(add as CFDictionary, nil)
    }

    static func get(_ account: String) -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var item: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &item)
        guard status == errSecSuccess, let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func delete(_ account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        SecItemDelete(query as CFDictionary)
    }
}

enum PreferenceStore {
    static let defaults = UserDefaults.standard

    static func string(_ key: String) -> String { defaults.string(forKey: key) ?? "" }
    static func set(_ value: String?, key: String) { defaults.set(value, forKey: key) }
    static func bool(_ key: String, default defaultValue: Bool = false) -> Bool {
        defaults.object(forKey: key) == nil ? defaultValue : defaults.bool(forKey: key)
    }
    static func set(_ value: Bool, key: String) { defaults.set(value, forKey: key) }
    static func int(_ key: String, default defaultValue: Int = 0) -> Int {
        defaults.object(forKey: key) == nil ? defaultValue : defaults.integer(forKey: key)
    }
    static func set(_ value: Int, key: String) { defaults.set(value, forKey: key) }
}

enum CacheStore {
    private static var folder: URL {
        let url = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("BetterHRBUST", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    static func save<T: Encodable>(_ value: T, name: String) {
        let url = folder.appendingPathComponent(name)
        if let data = try? JSONEncoder().encode(value) {
            try? data.write(to: url, options: .atomic)
        }
    }

    static func load<T: Decodable>(_ type: T.Type, name: String) -> T? {
        let url = folder.appendingPathComponent(name)
        guard let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }

    // A corrupt or unreadable archive must never be treated as an empty new archive.
    static func loadTimetableArchive() throws -> TimetableOverrideArchive? {
        let url = folder.appendingPathComponent("timetable-overrides-v1.json")
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        return try JSONDecoder().decode(TimetableOverrideArchive.self, from: Data(contentsOf: url))
    }

    static func saveTimetableArchive(_ archive: TimetableOverrideArchive) throws {
        let url = folder.appendingPathComponent("timetable-overrides-v1.json")
        try JSONEncoder().encode(archive).write(to: url, options: .atomic)
    }

    static func accountPrefix(realm: String, account: String) -> String {
        let input = TimetableAcademicScope.key([realm, account])
        return "academic-" + SHA256.hash(data: Data(input.utf8)).map { String(format: "%02x", $0) }.joined() + "-"
    }

    static func clearAcademic(prefix: String, keepLegacyOverrides: Bool = false) {
        let files = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? []
        for url in files where !prefix.isEmpty && url.lastPathComponent.hasPrefix(prefix) {
            try? FileManager.default.removeItem(at: url)
        }
        var names = ["timetable.json", "timetable-base-v1.json", "scores.json", "exams.json", "exam-history.json", "profile.json", "courses.json", "curriculum.json", "notices.json"]
        if !keepLegacyOverrides { names.append("overrides.json") }
        for name in names {
            try? FileManager.default.removeItem(at: folder.appendingPathComponent(name))
        }
    }
    static func clearGradeForecastSources() {
        let candidates = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? []
        for url in candidates where url.lastPathComponent.hasPrefix("grade-forecast-source-") && url.pathExtension == "json" {
            try? FileManager.default.removeItem(at: url)
        }
    }

}
