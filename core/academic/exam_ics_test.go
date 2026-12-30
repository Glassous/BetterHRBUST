package academic

import (
	"encoding/json"
	"os"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestExamIcsAcrossDeviceZones(t *testing.T) {
	b, err := os.ReadFile("../../shared/testdata/exam-ics.json")
	if err != nil {
		t.Fatal(err)
	}
	var cases []struct{ Text, Start, End string }
	if err = json.Unmarshal(b, &cases); err != nil {
		t.Fatal(err)
	}
	for _, c := range cases {
		t.Run(c.Text, func(t *testing.T) {
			for _, zone := range []*time.Location{nil, time.UTC, time.FixedZone("west", -8*3600), time.FixedZone("east", 9*3600)} {
				ev, ok := BuildExamIcsEvent(model.ExamRecord{Time: c.Text, CourseName: "示例"}, zone)
				if ok != (c.Start != "") {
					t.Fatalf("ok=%v expected %q", ok, c.Start)
				}
				if !ok {
					continue
				}
				stamp := time.Date(2026, 12, 30, 5, 30, 0, 0, time.FixedZone("UTC+8", 8*3600))
				ics := BuildIcsCalendar([]IcsEvent{ev}, "", stamp)
				lines := strings.Split(ics, "\r\n")
				if !strings.Contains(ics, "DTSTAMP:20261229T213000Z\r\n") {
					t.Fatal(ics)
				}
				var start, end string
				for _, l := range lines {
					if strings.HasPrefix(l, "DTSTART") {
						start = l
					}
					if strings.HasPrefix(l, "DTEND") {
						end = l
					}
				}
				timed := strings.HasPrefix(c.Start, "DTSTART:")
				if start != c.Start || end != c.End || strings.Contains(ics, "TRIGGER:-PT30M") != timed || strings.Contains(ics, "TRANSP:TRANSPARENT") == timed {
					t.Fatal(ics)
				}
				if !timed && !strings.Contains(ics, "SUMMARY:考试: 示例（时间待定）\r\n") {
					t.Fatal(ics)
				}
				if timed && strings.Index(ics, "DTSTART:") > strings.Index(ics, "BEGIN:VALARM") {
					t.Fatal(ics)
				}
			}
		})
	}
}
