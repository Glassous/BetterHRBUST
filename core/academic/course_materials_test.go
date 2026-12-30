package academic

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/parity"
	"net/url"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"testing"
)

func TestCourseMaterialLinksParity(t *testing.T) {
	d, err := parity.Dir()
	if err != nil {
		t.Fatal(err)
	}
	raw, err := os.ReadFile(filepath.Join(d, "scenarios", "course-material-links.json"))
	if err != nil {
		t.Fatal(err)
	}
	var f struct {
		Articles []struct {
			Title, URL  string
			Attachments []string
		}
		Cases []struct {
			ID, Name string
			Paths    []string
		}
		CommunityName string
	}
	if err = json.Unmarshal(raw, &f); err != nil {
		t.Fatal(err)
	}
	catalog := ResourceCatalog{}
	for _, a := range f.Articles {
		item := ResourceItem{Title: a.Title, URL: a.URL}
		for _, v := range a.Attachments {
			item.Attachments = append(item.Attachments, ResourceAttachment{Title: v})
		}
		catalog.Items = append(catalog.Items, item)
	}
	for _, c := range f.Cases {
		paths := []string{}
		for _, a := range MatchSchoolMaterials(catalog, c.ID, c.Name) {
			paths = append(paths, a.URL[strings.LastIndex(a.URL, "/")+1:])
		}
		if !reflect.DeepEqual(paths, c.Paths) {
			t.Fatalf("%s/%s: %v != %v", c.ID, c.Name, paths, c.Paths)
		}
	}
	links := CommunityCourseLinks(" " + f.CommunityName + " ")
	if len(links) != 4 || len(CommunityCourseLinks("  ")) != 0 {
		t.Fatal(links)
	}
	for i, l := range links {
		u, err := url.Parse(l.URL)
		if err != nil || u.Scheme != "https" || u.Host != "hrbustnekohub.vodyanitsa.top" || u.RawQuery != "" {
			t.Fatal(l.URL)
		}
		q, err := url.ParseQuery(strings.TrimPrefix(u.EscapedFragment(), "/?"))
		if err != nil || q.Get("course") != f.CommunityName {
			t.Fatal(l.URL, q)
		}
		if i < 3 && (len(q) != 2 || q.Get("tag") != l.Label) {
			t.Fatal(q)
		}
		if i == 3 && (len(q) != 1 || l.Label != "全部资料") {
			t.Fatal(q)
		}
	}
}
