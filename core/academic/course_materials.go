package academic

import (
	"golang.org/x/text/unicode/norm"
	"net/url"
	"regexp"
	"strings"
	"unicode/utf8"
)

type CourseMaterialLink struct{ Label, URL string }

const nekoCourseCatalog = "https://hrbustnekohub.vodyanitsa.top/#/?"

func CommunityCourseLinks(name string) []CourseMaterialLink {
	name = strings.TrimSpace(name)
	if name == "" {
		return nil
	}
	out := make([]CourseMaterialLink, 0, 4)
	for _, tag := range []string{"历年真题", "学长笔记", "实验报告", ""} {
		params := url.Values{"course": []string{name}}
		label := tag
		if tag == "" {
			label = "全部资料"
		} else {
			params.Set("tag", tag)
		}
		out = append(out, CourseMaterialLink{label, nekoCourseCatalog + params.Encode()})
	}
	return out
}

var quotedMaterialName = regexp.MustCompile(`《([^《》]+)》`)
var materialExt = regexp.MustCompile(`\.(?:docx?|xlsx?|pptx?|pdf|zip|rar|7z)$`)

func materialKey(s string) string {
	return strings.ToLower(strings.Join(strings.Fields(norm.NFKC.String(s)), " "))
}

// MatchSchoolMaterials matches a full course name, quoted name or standalone
// course code in an article/attachment. Course codes stay local.
func MatchSchoolMaterials(catalog ResourceCatalog, id, name string) []ResourceItem {
	id, name = materialKey(id), materialKey(name)
	var token *regexp.Regexp
	if utf8.RuneCountInString(id) >= 3 {
		token = regexp.MustCompile(`(^|[^\pL\pN_-])` + regexp.QuoteMeta(id) + `($|[^\pL\pN_-])`)
	}
	match := func(s string) bool {
		s = materialExt.ReplaceAllString(materialKey(s), "")
		if token != nil && token.MatchString(s) {
			return true
		}
		if name == "" {
			return false
		}
		if s == name {
			return true
		}
		for _, pair := range quotedMaterialName.FindAllStringSubmatch(s, -1) {
			if strings.TrimSpace(pair[1]) == name {
				return true
			}
		}
		return false
	}
	var out []ResourceItem
	for _, article := range catalog.Items {
		hit := match(article.Title)
		if !hit {
			for _, a := range article.Attachments {
				if match(a.Title) {
					hit = true
					break
				}
			}
		}
		if hit {
			out = append(out, article)
		}
	}
	return out
}
