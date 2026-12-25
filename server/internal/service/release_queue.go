package service

import (
	"container/heap"
	"strings"
)

// assetTask 表示一个待下载或待上传的附件任务。
type assetTask struct {
	Tag      string
	Name     string
	Size     int64
	Priority int
	Force    bool
	seq      uint64 // FIFO tie-breaker
}

// assetPriority 计算附件转存优先级（数值越小越优先）：
//   - P0 (0): 移动客户端最高频包（*-android.apk, *-ios-unsigned.ipa）
//   - P1 (1): 桌面常用安装器（windows-setup.exe, macos-*.dmg / .pkg）
//   - P2 (2): 其他独立安装包（.deb / .rpm / portable .zip / .app.zip 等）
//   - P3 (3): 整合大包（*-desktop-all.zip）
func assetPriority(name string) int {
	lower := strings.ToLower(strings.TrimSpace(name))
	switch {
	case strings.HasSuffix(lower, "-android.apk"), strings.HasSuffix(lower, "-ios-unsigned.ipa"):
		return 0
	case strings.HasSuffix(lower, "-desktop-all.zip"), strings.HasSuffix(lower, "desktop-all.zip"):
		return 3
	case strings.Contains(lower, "windows") && strings.HasSuffix(lower, "-setup.exe"),
		strings.Contains(lower, "windows-setup.exe"),
		strings.Contains(lower, "macos") && (strings.HasSuffix(lower, ".dmg") || strings.HasSuffix(lower, ".pkg")):
		return 1
	default:
		return 2
	}
}

type taskHeap []assetTask

func (h taskHeap) Len() int { return len(h) }

func (h taskHeap) Less(i, j int) bool {
	if h[i].Priority != h[j].Priority {
		return h[i].Priority < h[j].Priority
	}
	if h[i].Size > 0 && h[j].Size > 0 && h[i].Size != h[j].Size {
		return h[i].Size < h[j].Size
	}
	return h[i].seq < h[j].seq
}

func (h taskHeap) Swap(i, j int) { h[i], h[j] = h[j], h[i] }

func (h *taskHeap) Push(x any) { *h = append(*h, x.(assetTask)) }

func (h *taskHeap) Pop() any {
	old := *h
	n := len(old)
	item := old[n-1]
	*h = old[:n-1]
	return item
}

// priorityTaskQueue 是带容量上限与去重的内存小顶堆（需由调用方持锁或通过内部方法操作）。
type priorityTaskQueue struct {
	items   taskHeap
	present map[string]bool
	maxCap  int
	nextSeq uint64
	notify  chan struct{}
}

func newPriorityTaskQueue(maxCap int) *priorityTaskQueue {
	if maxCap <= 0 {
		maxCap = 1024
	}
	return &priorityTaskQueue{
		present: make(map[string]bool),
		maxCap:  maxCap,
		notify:  make(chan struct{}, 1),
	}
}

func (q *priorityTaskQueue) push(t assetTask) bool {
	key := assetKey(t.Tag, t.Name)
	if q.present[key] || len(q.items) >= q.maxCap {
		return false
	}
	q.nextSeq++
	t.seq = q.nextSeq
	heap.Push(&q.items, t)
	q.present[key] = true
	select {
	case q.notify <- struct{}{}:
	default:
	}
	return true
}

func (q *priorityTaskQueue) pop() (assetTask, bool) {
	if len(q.items) == 0 {
		return assetTask{}, false
	}
	item := heap.Pop(&q.items).(assetTask)
	delete(q.present, assetKey(item.Tag, item.Name))
	if len(q.items) > 0 {
		select {
		case q.notify <- struct{}{}:
		default:
		}
	}
	return item, true
}

func (q *priorityTaskQueue) contains(key string) bool {
	return q.present[key]
}

func (q *priorityTaskQueue) len() int {
	return len(q.items)
}
