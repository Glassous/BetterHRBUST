package app

import (
	"encoding/json"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

// cacheEnvelope 是现拉数据缓存的落盘信封：值 + 写入时间戳。
type cacheEnvelope[T any] struct {
	SavedAt int64 `json:"savedAt"`
	Value   T     `json:"value"`
}

func readCache[T any](s *State, key string) (T, bool) {
	var value T
	raw, ok := s.Snapshot.Get(key)
	if !ok || raw == "" {
		return value, false
	}
	var env cacheEnvelope[T]
	if json.Unmarshal([]byte(raw), &env) != nil {
		return value, false
	}
	return env.Value, true
}

// persistCache 尽力把现拉结果写回 storage.json；失败不影响本次展示。
func (s *State) persistCache(key string, value any) {
	if s.DisableIO {
		return
	}
	raw, err := json.Marshal(cacheEnvelope[any]{SavedAt: time.Now().UnixMilli(), Value: value})
	if err != nil {
		return
	}
	_, _ = s.Writer.Apply(store.Patch{Set: map[string]string{key: string(raw)}})
}

// deleteDesktopCaches 删除全部现拉数据缓存（切换教务基址时旧缓存失效）。
func (s *State) deleteDesktopCaches() {
	s.portalCache = nil
	if s.DisableIO {
		return
	}
	_, _ = s.Writer.Apply(store.Patch{Delete: model.DesktopCacheKeys()})
}

// classroomBuildingsCache 记录教学楼列表所属的教学区，恢复时校验级联一致性。
type classroomBuildingsCache struct {
	AreaID  string                       `json:"areaId"`
	Options campus.ClassroomQueryOptions `json:"options"`
}

// classroomScheduleCache 记录周占用表的完整查询参数，恢复时对齐筛选下拉。
type classroomScheduleCache struct {
	AreaID     string                       `json:"areaId"`
	BuildingID string                       `json:"buildingId"`
	Week       int                          `json:"week"`
	Schedule   campus.ClassroomWeekSchedule `json:"schedule"`
}

type courseSearchCache struct {
	Keyword     string                    `json:"keyword"`
	KeywordType int                       `json:"keywordType"`
	Result      campus.CourseSearchResult `json:"result"`
}

// portalCache 是门户栏目列表与文章详情的离线缓存（按栏目#页 / 文章 ID 索引）。
type portalCache struct {
	Columns   map[string][]campus.PortalArticleItem `json:"columns,omitempty"`
	Articles  map[string]campus.PortalArticleDetail `json:"articles,omitempty"`
	Downloads []campus.PortalDownloadGroup          `json:"downloads,omitempty"`
}

const (
	maxPortalCachedColumns  = 24
	maxPortalCachedArticles = 60
)

func (s *State) portalColumnCache(key string) ([]campus.PortalArticleItem, bool) {
	if s.portalCache == nil {
		return nil, false
	}
	items, ok := s.portalCache.Columns[key]
	return items, ok
}

func (s *State) persistPortalColumn(key string, items []campus.PortalArticleItem) {
	if s.portalCache == nil {
		s.portalCache = &portalCache{}
	}
	if s.portalCache.Columns == nil {
		s.portalCache.Columns = make(map[string][]campus.PortalArticleItem)
	}
	s.portalCache.Columns[key] = items
	for len(s.portalCache.Columns) > maxPortalCachedColumns {
		for k := range s.portalCache.Columns {
			if k != key {
				delete(s.portalCache.Columns, k)
				break
			}
		}
	}
	s.persistCache(model.KeyCachePortal, s.portalCache)
}

func (s *State) portalArticleCache(id string) (campus.PortalArticleDetail, bool) {
	if s.portalCache == nil {
		return campus.PortalArticleDetail{}, false
	}
	detail, ok := s.portalCache.Articles[id]
	return detail, ok
}

func (s *State) persistPortalArticle(id string, detail campus.PortalArticleDetail) {
	if s.portalCache == nil {
		s.portalCache = &portalCache{}
	}
	if s.portalCache.Articles == nil {
		s.portalCache.Articles = make(map[string]campus.PortalArticleDetail)
	}
	s.portalCache.Articles[id] = detail
	for len(s.portalCache.Articles) > maxPortalCachedArticles {
		for k := range s.portalCache.Articles {
			if k != id {
				delete(s.portalCache.Articles, k)
				break
			}
		}
	}
	s.persistCache(model.KeyCachePortal, s.portalCache)
}

// restoreCachedLoads 启动时把上次成功拉取的现拉数据恢复为「离线缓存」态：
// 页面立即有数据可看，刷新成功后 Stale 清除；网络失败保留缓存值并提示。
func (s *State) restoreCachedLoads() {
	cs := &s.Classroom
	if options, ok := readCache[campus.ClassroomQueryOptions](s, model.KeyCacheClassroomOptions); ok && len(options.Areas) > 0 {
		cs.Options.Value, cs.Options.Ready, cs.Options.Stale = options, true, true
	}
	if buildings, ok := readCache[classroomBuildingsCache](s, model.KeyCacheClassroomBuildings); ok && cs.Options.Ready {
		for i, area := range cs.Options.Value.Areas {
			if area.ID == buildings.AreaID {
				cs.Area = i
				cs.Buildings.Value, cs.Buildings.Ready, cs.Buildings.Stale = buildings.Options, true, true
				break
			}
		}
	}
	if schedule, ok := readCache[classroomScheduleCache](s, model.KeyCacheClassroomSchedule); ok && cs.Buildings.Ready {
		buildingIdx := -1
		for i, building := range cs.Buildings.Value.Buildings {
			if building.ID == schedule.BuildingID {
				buildingIdx = i
				break
			}
		}
		if buildingIdx >= 0 {
			cs.Building = buildingIdx
			for i, week := range cs.Options.Value.Weeks {
				if week.ID == schedule.Week {
					cs.Week = i
					break
				}
			}
			cs.Schedule.Value, cs.Schedule.Ready, cs.Schedule.Stale = schedule.Schedule, true, true
		}
	}
	if tasks, ok := readCache[[]campus.EvaluationTask](s, model.KeyCacheEvaluationTasks); ok {
		s.Evaluation.Tasks.Value, s.Evaluation.Tasks.Ready, s.Evaluation.Tasks.Stale = tasks, true, true
	}
	if scores, ok := readCache[campus.SkillTestScores](s, model.KeyCacheSkillTests); ok {
		s.SkillTests.Value, s.SkillTests.Ready, s.SkillTests.Stale = scores, true, true
	}
	if search, ok := readCache[courseSearchCache](s, model.KeyCacheCourseSearch); ok && search.Keyword != "" {
		s.CourseSearch.Keyword, s.CourseSearch.KeywordType = search.Keyword, search.KeywordType
		s.CourseSearch.Results.Value, s.CourseSearch.Results.Ready, s.CourseSearch.Results.Stale = search.Result, true, true
	}
	if portal, ok := readCache[portalCache](s, model.KeyCachePortal); ok {
		s.portalCache = &portal
		if len(portal.Downloads) > 0 {
			s.Portal.Downloads.Value = portal.Downloads
			s.Portal.Downloads.Ready = true
			s.Portal.Downloads.Stale = true
		}
	}
}
