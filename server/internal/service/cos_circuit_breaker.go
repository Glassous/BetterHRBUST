package service

import (
	"log"
	"sync"
	"time"
)

const (
	bytesPerMB             = 1024 * 1024
	minEstimatedAssetBytes = bytesPerMB
	defaultLargeAssetMB    = 20
)

// COSCircuitTierConfig 单个包体分档（小包 / 大包）的预估下行流量熔断阈值。
type COSCircuitTierConfig struct {
	HourlyLimitMB int64
	DailyLimitMB  int64
}

// COSCircuitConfig 小包/大包分级流量熔断配置（0 表示该维度不限流）。
type COSCircuitConfig struct {
	LargeAssetThresholdMB int64
	Small                 COSCircuitTierConfig
	Large                 COSCircuitTierConfig
}

// COSCircuitTierSnapshot 单个分档的当前熔断状态快照（供 Admin 状态页展示）。
type COSCircuitTierSnapshot struct {
	Open          bool  `json:"open"`
	HourlyUsedMB  int64 `json:"hourlyUsedMB"`
	HourlyLimitMB int64 `json:"hourlyLimitMB"`
	DailyUsedMB   int64 `json:"dailyUsedMB"`
	DailyLimitMB  int64 `json:"dailyLimitMB"`
}

// COSCircuitSnapshot 汇总小包与大包的当前熔断状态。
type COSCircuitSnapshot struct {
	LargeAssetThresholdMB int64                  `json:"largeAssetThresholdMB"`
	Small                 COSCircuitTierSnapshot `json:"small"`
	Large                 COSCircuitTierSnapshot `json:"large"`
}

type tierWindowState struct {
	name             string
	hourlyLimitBytes int64
	dailyLimitBytes  int64
	hourWindow       time.Time
	dayWindow        time.Time
	hourlyUsedBytes  int64
	dailyUsedBytes   int64
	wasOpen          bool
}

func newTierWindowState(name string, cfg COSCircuitTierConfig) tierWindowState {
	hourly := cfg.HourlyLimitMB
	if hourly < 0 {
		hourly = 0
	}
	daily := cfg.DailyLimitMB
	if daily < 0 {
		daily = 0
	}
	return tierWindowState{
		name:             name,
		hourlyLimitBytes: hourly * bytesPerMB,
		dailyLimitBytes:  daily * bytesPerMB,
	}
}

func (s *tierWindowState) rotateLocked(now time.Time) {
	utc := now.UTC()
	hour := utc.Truncate(time.Hour)
	day := utc.Truncate(24 * time.Hour)
	rotated := false
	if !s.hourWindow.Equal(hour) {
		s.hourWindow = hour
		s.hourlyUsedBytes = 0
		rotated = true
	}
	if !s.dayWindow.Equal(day) {
		s.dayWindow = day
		s.dailyUsedBytes = 0
		rotated = true
	}
	if rotated && !s.isOpenLocked() {
		s.wasOpen = false
	}
}

func (s *tierWindowState) isOpenLocked() bool {
	if s.hourlyLimitBytes > 0 && s.hourlyUsedBytes >= s.hourlyLimitBytes {
		return true
	}
	if s.dailyLimitBytes > 0 && s.dailyUsedBytes >= s.dailyLimitBytes {
		return true
	}
	return false
}

func (s *tierWindowState) snapshotLocked(now time.Time) COSCircuitTierSnapshot {
	s.rotateLocked(now)
	return COSCircuitTierSnapshot{
		Open:          s.wasOpen || s.isOpenLocked(),
		HourlyUsedMB:  roundBytesToMB(s.hourlyUsedBytes),
		HourlyLimitMB: s.hourlyLimitBytes / bytesPerMB,
		DailyUsedMB:   roundBytesToMB(s.dailyUsedBytes),
		DailyLimitMB:  s.dailyLimitBytes / bytesPerMB,
	}
}

func (s *tierWindowState) allowLocked(estimatedBytes int64, countUsage bool, now time.Time) bool {
	s.rotateLocked(now)
	if s.hourlyLimitBytes == 0 && s.dailyLimitBytes == 0 {
		s.wasOpen = false
		return true
	}
	if s.isOpenLocked() {
		return false
	}
	if !countUsage {
		if s.wasOpen {
			s.wasOpen = false
			log.Printf("[release] COS %s 流量熔断已恢复", s.name)
		}
		return true
	}
	if estimatedBytes < minEstimatedAssetBytes {
		estimatedBytes = minEstimatedAssetBytes
	}
	exceedHourly := s.hourlyLimitBytes > 0 && s.hourlyUsedBytes+estimatedBytes > s.hourlyLimitBytes
	exceedDaily := s.dailyLimitBytes > 0 && s.dailyUsedBytes+estimatedBytes > s.dailyLimitBytes
	if exceedHourly || exceedDaily {
		if !s.wasOpen {
			s.wasOpen = true
			log.Printf("[release] COS %s 预估下行流量触发熔断（小时 %d/%d MB，日 %d/%d MB），已自动回退 GitHub Release",
				s.name,
				roundBytesToMB(s.hourlyUsedBytes), s.hourlyLimitBytes/bytesPerMB,
				roundBytesToMB(s.dailyUsedBytes), s.dailyLimitBytes/bytesPerMB,
			)
		}
		return false
	}
	s.hourlyUsedBytes += estimatedBytes
	s.dailyUsedBytes += estimatedBytes
	if s.wasOpen {
		s.wasOpen = false
		log.Printf("[release] COS %s 流量熔断已恢复", s.name)
	}
	return true
}

func roundBytesToMB(b int64) int64 {
	if b <= 0 {
		return 0
	}
	return (b + bytesPerMB - 1) / bytesPerMB
}

// COSCircuitBreaker 按「小包 / 大包」两个独立分档追踪 COS 预估下行流量；
// 任意分档触发小时/日阈值后仅该分档临时回退 GitHub Release，另一分档不受影响。
type COSCircuitBreaker struct {
	mu                  sync.Mutex
	largeThresholdBytes int64
	small               tierWindowState
	large               tierWindowState
}

// NewCOSCircuitBreaker 构造分级流量熔断器。
func NewCOSCircuitBreaker(cfg COSCircuitConfig) *COSCircuitBreaker {
	thresholdMB := cfg.LargeAssetThresholdMB
	if thresholdMB <= 0 {
		thresholdMB = defaultLargeAssetMB
	}
	return &COSCircuitBreaker{
		largeThresholdBytes: thresholdMB * bytesPerMB,
		small:               newTierWindowState("小包", cfg.Small),
		large:               newTierWindowState("大包", cfg.Large),
	}
}

func (b *COSCircuitBreaker) tierForSize(size int64) *tierWindowState {
	if size > b.largeThresholdBytes {
		return &b.large
	}
	return &b.small
}

// Allow 判断本次下载是否允许走 COS；countUsage 为 true 时累加本次预估流量。
func (b *COSCircuitBreaker) Allow(assetSize int64, countUsage bool, now time.Time) bool {
	if b == nil {
		return true
	}
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.tierForSize(assetSize).allowLocked(assetSize, countUsage, now)
}

// Snapshot 返回小包与大包当前熔断状态快照。
func (b *COSCircuitBreaker) Snapshot(now time.Time) *COSCircuitSnapshot {
	if b == nil {
		return nil
	}
	b.mu.Lock()
	defer b.mu.Unlock()
	return &COSCircuitSnapshot{
		LargeAssetThresholdMB: b.largeThresholdBytes / bytesPerMB,
		Small:                 b.small.snapshotLocked(now),
		Large:                 b.large.snapshotLocked(now),
	}
}
