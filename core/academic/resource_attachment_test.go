package academic

import "testing"

func TestResourceSearchPreservesArticlesAndMatchedFilenames(t *testing.T) {
	files := []ResourceAttachment{{Title: "ＦＯＯ-申请.pdf", URL: "https://school.example/1"}, {Title: "受理说明", URL: "https://school.example/2"}, {Title: "", URL: "https://school.example/secretfilename"}}
	item := ResourceItem{ID: "one", Title: "办事指南", Category: "办事", Attachments: files}
	catalog := ResourceCatalog{Items: []ResourceItem{item, {ID: "two", Title: "同名文章", Category: "教学", Attachments: files[:1]}}}
	for _, tc := range []struct {
		category, term  string
		articles, files int
	}{{"", "foo-", 2, 1}, {"办事", " Foo- ", 1, 1}, {"教学", "ＦｏＯ", 1, 1}, {"办事", "办事指南", 1, 3}, {"办事", "   ", 1, 3}, {"其他", "foo", 0, 0}, {"", "secretfilename", 0, 0}} {
		got := FilterResources(catalog, tc.category, tc.term)
		if len(got) != tc.articles {
			t.Errorf("%+v: %d articles", tc, len(got))
			continue
		}
		if len(got) > 0 && (len(got[0].Attachments) != tc.files || got[0].Attachments[0] != files[0]) {
			t.Errorf("%+v: wrong files %+v", tc, got[0])
		}
	}
	if len(catalog.Items[0].Attachments) != 3 || catalog.Items[0].Attachments[1].Title != "受理说明" {
		t.Fatal("search rewrote original snapshot")
	}
}
