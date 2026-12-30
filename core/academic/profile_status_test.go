package academic

import (
	"encoding/json"
	"os"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestVerifiedProfileStatusCacheAndMask(t *testing.T) {
	raw, err := os.ReadFile("../../shared/testdata/profile-status.json")
	if err != nil {
		t.Fatal(err)
	}
	var vectors struct {
		Cache []struct {
			Name, Status string
			Profile      map[string]any
		}
	}
	if err := json.Unmarshal(raw, &vectors); err != nil {
		t.Fatal(err)
	}
	for _, tc := range vectors.Cache {
		t.Run(tc.Name, func(t *testing.T) {
			p := model.DecodeProfile(tc.Profile)
			m := MaskProfile(p)
			if p.Status != tc.Status || p.StatusKnown != (tc.Status != "") || m.Status != tc.Status || m.StatusKnown != (tc.Status != "") {
				t.Fatalf("decoded=(%q,%v) masked=(%q,%v)", p.Status, p.StatusKnown, m.Status, m.StatusKnown)
			}
		})
	}
	if got := MaskProfile(model.Profile{Status: "在籍（注册）"}); got.Status != "" || got.StatusKnown {
		t.Fatal("raw legacy unverified status escaped masking")
	}
}
