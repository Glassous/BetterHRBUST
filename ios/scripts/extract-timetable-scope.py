#!/usr/bin/env python3
"""Foundation regression harness: extract actual AppState and CacheStore code, substituting only I/O roots and clock."""
from pathlib import Path
import sys

app = Path(sys.argv[1]).read_text()
store = Path(sys.argv[2]).read_text()
template = Path(sys.argv[3]).read_text()
parts = []
for start, end in (
    ("    func restoreCache()", "    func persistCache()"),
    ("    func persistCache()", "    #if DEBUG\n    func enterDemo"),
    ("    func login(username:", "    private func showSyncBanner"),
    ("    private var timetableRealm:", "    func effectiveCells(week:"),
):
    a = app.index(start)
    b = app.index(end, a)
    part = app[a:b].replace("now: Date()", "now: fixtureNow").replace("SchoolCalendar.load()", "fixtureCalendar")
    parts.append(part)

a = store.index("enum CacheStore {")
b = store.index("    static func save<T: Encodable>", a)
cache = "enum CacheStore {\n    static var folder: URL = URL(fileURLWithPath: \"/unused\")\n" + store[b:]
Path(sys.argv[4]).write_text(template.replace("// __CACHE__", cache).replace("// __METHODS__", "\n".join(parts)))
