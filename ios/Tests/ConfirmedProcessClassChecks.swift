import Foundation

@main struct ConfirmedProcessClassChecks {
    static func main() {
        let suite = "process-choice-test-" + UUID().uuidString
        let db = UserDefaults(suiteName: suite)!
        defer { db.removePersistentDomain(forName: suite) }
        let guest = ConfirmedProcessClass.scope(signedIn:false, username:"sample-A", profileNumber:"sample-A")
        let a = ConfirmedProcessClass.scope(signedIn:true, username:"sample-A", profileNumber:"sample-A")
        let b = ConfirmedProcessClass.scope(signedIn:true, username:"sample-B", profileNumber:"sample-B")
        let unknown = ConfirmedProcessClass.scope(signedIn:true, username:"sample-A", profileNumber:"sample-B")
        let demo = ConfirmedProcessClass.scope(signedIn:true, username:"sample-A", profileNumber:"sample-A", demo:true)
        precondition(unknown == nil && a != b && a != guest && a != demo)
        db.set("旧设备班级", forKey:"teaching_process_class")
        precondition(ConfirmedProcessClass.load(scope:guest,defaults:db) == nil)
        precondition(ConfirmedProcessClass.load(scope:a,defaults:db) == nil)
        let west = ConfirmedProcessClass(campus:"示例西校区",name:"样例班")
        let east = ConfirmedProcessClass(campus:"示例东校区",name:"样例班")
        let campuses = [ProcessCampus(name:west.campus,classes:[ProcessClass(name:west.name,hours:8,patternIndex:1)]),
                        ProcessCampus(name:east.campus,classes:[ProcessClass(name:east.name,hours:12,patternIndex:2)])]
        precondition(east.resolve(in:campuses)?.patternIndex == 2)
        precondition(west.resolve(in:[campuses[1]]) == nil)
        precondition(ConfirmedProcessClass(campus:"",name:east.name).resolve(in:campuses) == nil)
        ConfirmedProcessClass.save(west,scope:a,defaults:db)
        precondition(ConfirmedProcessClass.load(scope:b,defaults:db) == nil)
        ConfirmedProcessClass.save(east,scope:b,defaults:db)
        ConfirmedProcessClass.save(east,scope:unknown,defaults:db)
        precondition(ConfirmedProcessClass.load(scope:a,defaults:db) == west)
        precondition(ConfirmedProcessClass.load(scope:guest,defaults:db) == nil)
        ConfirmedProcessClass.save(nil,scope:b,defaults:db)
        precondition(ConfirmedProcessClass.load(scope:b,defaults:db) == nil)
        precondition(ConfirmedProcessClass.load(scope:a,defaults:db) == west)
        print("iOS: A/B/guest/demo, stale identity, same-name campuses, removed school class and scoped clear passed")
    }
}
