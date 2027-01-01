"""Host regression for iOS aTrust HTTP checks.

Run: SWIFTC=/path/to/swiftc python3 ios/scripts/test-atrust-online-proof.py
Uses production URLSession/URLProtocol and CookieBox. The Linux adapter replaces
UIKit/Combine declarations, preferences, password encryption (must not execute),
and non-UTF8 charset fallback, which are outside the synthetic HTTP fixtures.
"""
import os,pathlib,subprocess,tempfile
r=pathlib.Path(__file__).resolve().parents[2]
tmp=tempfile.TemporaryDirectory(prefix='bth-atrust-proof-')
dest=pathlib.Path(tmp.name)
core=r/'ios/BetterHRBUST/Core'
def put(name,s): (dest/name).write_text(s)
a=(core/'ATrustClient.swift').read_text()
a=a.replace('import CommonCrypto','import FoundationNetworking').replace('import UIKit','')
# Linux host cannot link CommonCrypto or UIKit; the test exercises network requests only, never password encryption or demo art.
start=a.index('    static func encryptCasPassword(')
end=a.index('    func hasWebProxyToken()',start)
a=a[:start]+'''    static func encryptCasPassword(password: String, salt: String) throws -> String {
        fatalError("Password encryption is not exercised by this host fixture")
    }

'''+a[end:]
put('ATrustClient.swift',a)
app=(r/'ios/BetterHRBUST/App/AppState.swift').read_text()
start=app.index('    func verifyATrustOnStartup() async')
end=app.index('\n    func applyLaunchArguments()',start)
put('StartupHarness.swift',"""import Foundation
enum ConnectionMode { case atrust, direct }
final class StartupHarness {
    let atrust: ATrustClient
    var connectionMode: ConnectionMode = .atrust
    var isDemoMode = false
    init(_ atrust: ATrustClient) { self.atrust = atrust }
    func applyConnectionMode(_ mode:ConnectionMode) { connectionMode = mode }
"""+app[start:end]+"\n}\n")

h=(core/'AcademicHttpClient.swift').read_text()
h=h.replace('config.waitsForConnectivity = false', '')  # read-only on Linux
# Keep the real client and cookie restoration code. Keychain I/O is simulated.
put('CookieBox.swift',h.replace('import Foundation','import Foundation\nimport FoundationNetworking',1))
m=(core/'Models.swift').read_text()
g=(core/'GpaCalculator.swift').read_text()
put('Platform.swift','''import Foundation
import FoundationNetworking
protocol ObservableObject {}
@propertyWrapper struct Published<Value> {
 var wrappedValue:Value
}
enum PreferenceStore {
 static func string(_ key: String) -> String { "" }
 static func set(_ value: String, key:String) {}
}
enum KeychainStore {
 static var entries: [String: String] = [:]
 static func set(_ value: String, account: String) { entries[account] = value }
 static func get(_ account: String) -> String? { entries[account] }
 static func delete(_ account: String) { entries[account] = nil }
}
enum AcademicParsers {
 static func isLoginPage(_ html: String) -> Bool { false }
}
enum CharsetDecoder {
 static let gbk = String.Encoding.utf8
 static func encodeGBK(_ value: String) -> Data { Data(value.utf8) }
 static func decode(_ data:Data,contentType:String?,preferred:String.Encoding)->String { String(decoding:data,as:UTF8.self) }
}
enum L10n {
 static func t(_ zh: String, _ en: String) -> String { zh }
}
'''+m[m.index('enum AcademicError: LocalizedError'):m.index('/// The account realm')]+g[g.index('extension String {'):g.index('extension ScoreItem:')])
swift=os.environ.get('SWIFTC','swiftc')
subprocess.run([str(swift),'-swift-version','5','-o',str(dest/'runner'),*[str(x) for x in dest.glob('*.swift')],str(r/'ios/scripts/ATrustOnlineProofFixture.swift')],check=True)
subprocess.run([str(dest/'runner')],check=True)
