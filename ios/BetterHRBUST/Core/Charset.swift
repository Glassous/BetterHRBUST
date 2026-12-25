import Foundation

enum CharsetDecoder {
    static let gbk: String.Encoding = {
        let cf = CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.GB_18030_2000.rawValue))
        return String.Encoding(rawValue: cf)
    }()

    static func decode(_ data: Data, contentType: String?, preferred: String.Encoding) -> String {
        if let charset = charset(from: contentType), charset.lowercased() != "iso-8859-1" {
            if let encoding = encoding(named: charset), let text = String(data: data, encoding: encoding) {
                if replacementRatio(text) < 0.02 { return text }
            }
        }
        if let text = String(data: data, encoding: preferred), replacementRatio(text) < 0.05 {
            return text
        }
        if let sniffed = sniffMeta(data), let encoding = encoding(named: sniffed), let text = String(data: data, encoding: encoding) {
            return text
        }
        if let utf8 = String(data: data, encoding: .utf8), replacementRatio(utf8) < 0.05 {
            return utf8
        }
        return String(data: data, encoding: gbk) ?? String(decoding: data, as: UTF8.self)
    }

    static func encodeGBK(_ text: String) -> Data {
        text.data(using: gbk) ?? Data(text.utf8)
    }

    private static func charset(from contentType: String?) -> String? {
        guard let contentType else { return nil }
        return contentType.firstMatch(#"charset\s*=\s*([^\s;]+)"#)?.trimmingCharacters(in: CharacterSet(charactersIn: "\"'"))
    }

    private static func encoding(named name: String) -> String.Encoding? {
        switch name.lowercased() {
        case "utf-8", "utf8": return .utf8
        case "gbk", "gb2312", "gb18030", "gb_2312-80": return gbk
        default:
            let cf = CFStringConvertIANACharSetNameToEncoding(name as CFString)
            if cf == kCFStringEncodingInvalidId { return nil }
            return String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(cf))
        }
    }

    private static func sniffMeta(_ data: Data) -> String? {
        let prefix = data.prefix(2048)
        let ascii = String(decoding: prefix, as: UTF8.self)
        return ascii.firstMatch(#"charset\s*=\s*['\"]?([A-Za-z0-9_\-]+)"#)
    }

    private static func replacementRatio(_ text: String) -> Double {
        guard !text.isEmpty else { return 0 }
        let count = text.filter { $0 == "\u{FFFD}" }.count
        return Double(count) / Double(text.count)
    }
}
