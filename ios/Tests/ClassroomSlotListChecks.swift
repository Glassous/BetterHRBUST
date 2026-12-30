import Foundation

@main
struct ClassroomSlotListChecks {
    // The additional flag is consumed by clients which store room-day coverage.
    static func confirmed(_ room: ClassroomRoom) throws -> ClassroomRoom {
        var entry = try JSONSerialization.jsonObject(with: JSONEncoder().encode(room)) as! [String: Any]
        entry["occupancyVerified"] = true
        return try JSONDecoder().decode(ClassroomRoom.self, from: JSONSerialization.data(withJSONObject: entry))
    }

    static func main() throws {
        let day = 3
        let mixed = ClassroomRoom(name: "测试甲", occupancy: stride(from: 2, through: 12, by: 2).map {
            ClassroomOccupancy(day: day, start: $0, span: 1, type: "course")
        })
        let all = AcademicParsers.freeSlots(rooms: [try confirmed(mixed)], day: day, minSpan: 1)
        let two = ClassroomSlotList(minimum: 2, all: all)
        precondition(two.matches.isEmpty && two.emptyDescription == "有空档，最长 1 节")
        let one = ClassroomSlotList(minimum: 1, all: all)
        precondition(one.visible(expanded: false).map(ClassroomSlotList.label) == ["第 1 节", "第 3 节"])
        let expanded = one.visible(expanded: true)
        precondition(expanded.count == 6 && ClassroomSlotList.label(expanded.last!) == "第 11 节")
        precondition(one.visible(expanded: false).count == 2)
        let busy = ClassroomRoom(name: "测试乙", occupancy: [.init(day: day, start: 1, span: 12, type: "course")])
        let none = ClassroomSlotList(minimum: 1, all: AcademicParsers.freeSlots(rooms: [try confirmed(busy)], day: day, minSpan: 1))
        precondition(none.visible(expanded: true).isEmpty && none.emptyDescription == "未查到空档")
        let long = FreeClassroomSlot(room: "测试丙", day: day, start: 9, span: 4)
        precondition(ClassroomSlotList.label(long) == "第 9–12 节")
        print("PASS: alternate free periods, full room, expanding and collapsing the list, single-period and range labels")
    }
}
