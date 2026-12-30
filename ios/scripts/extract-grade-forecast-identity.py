#!/usr/bin/env python3
"""Foundation host: exact production AppState methods and CacheStore with only I/O roots/HTTP substituted."""
from pathlib import Path
import sys
app=Path(sys.argv[1]).read_text()
store=Path(sys.argv[2]).read_text()
template=Path(sys.argv[3]).read_text()
parts=[]
for start,end in (
    ("    func applyConnectionMode(", "    #if DEBUG\n    func enterDemo"),
    ("    func login(username:", "    private func showSyncBanner"),
):
    a=app.index(start);b=app.index(end,a)
    parts.append(app[a:b])
a=store.index("enum CacheStore {")
b=store.index("    static func save<T: Encodable>",a)
cache='enum CacheStore {\n    static var folder: URL = URL(fileURLWithPath: "/unused")\n'+store[b:]
Path(sys.argv[4]).write_text(template.replace("// __CACHE__",cache).replace("// __METHODS__","\n".join(parts)))
