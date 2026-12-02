package academic

import (
	_ "embed"
	"encoding/json"
	"strings"
	"sync"
)

// resources.json 是 `shared/resources.json` 的副本。
//
// `snapshots_embed_test.go` 逐字节校验两者一致，防止副本漂移。
//
//go:embed resources.json
var resourcesJSON []byte

// ResourceAttachment 是资料条目的可下载附件。
type ResourceAttachment struct {
	Title string `json:"title"`
	URL   string `json:"url"`
}

// ResourceCategory 是公开资料的分类目录。
type ResourceCategory struct {
	Name  string `json:"name"`
	URL   string `json:"url"`
	Count int    `json:"count"`
}

// ResourceItem 是单条教务公开资料。
type ResourceItem struct {
	ID          string               `json:"id"`
	Title       string               `json:"title"`
	Category    string               `json:"category"`
	Date        string               `json:"date"`
	URL         string               `json:"url"`
	Attachments []ResourceAttachment `json:"attachments"`
}

// ResourceCatalog 是教务处公开资料目录快照。
type ResourceCatalog struct {
	Source     string             `json:"source"`
	UpdatedAt  string             `json:"updatedAt"`
	Categories []ResourceCategory `json:"categories"`
	Items      []ResourceItem     `json:"items"`
}

var (
	resourcesOnce    sync.Once
	resourcesCatalog ResourceCatalog
	resourcesErr     error
)

// LoadResources 返回内嵌的教务处公开资料目录快照。
func LoadResources() (ResourceCatalog, error) {
	resourcesOnce.Do(func() {
		resourcesErr = json.Unmarshal(resourcesJSON, &resourcesCatalog)
	})
	return resourcesCatalog, resourcesErr
}

// FilterResources 按分类名与标题关键词筛选资料目录（对齐 ResourcesView.vue 口径）。
func FilterResources(catalog ResourceCatalog, category, keyword string) []ResourceItem {
	cat := strings.TrimSpace(category)
	kw := strings.ToLower(strings.TrimSpace(keyword))
	out := make([]ResourceItem, 0, len(catalog.Items))
	for _, item := range catalog.Items {
		if cat != "" && item.Category != cat {
			continue
		}
		if kw != "" && !strings.Contains(strings.ToLower(item.Title), kw) {
			continue
		}
		out = append(out, item)
	}
	return out
}

// SearchResources 直接检索内嵌公开资料目录。
func SearchResources(category, keyword string) ([]ResourceItem, error) {
	catalog, err := LoadResources()
	if err != nil {
		return nil, err
	}
	return FilterResources(catalog, category, keyword), nil
}
