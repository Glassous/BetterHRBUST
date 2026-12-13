package theme

import (
	"math"
	"sync"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
)

// HarbinLat 与 HarbinLon 为哈尔滨（哈尔滨理工大学）地理坐标。
const (
	HarbinLat = 45.75
	HarbinLon = 126.65
)

var (
	harbinLocOnce sync.Once
	harbinLoc     *time.Location
)

// HarbinLocation 返回 Asia/Shanghai 时区（在缺少系统 tzdata 的环境下自动回退至固定 UTC+8）。
func HarbinLocation() *time.Location {
	harbinLocOnce.Do(func() {
		if loc, err := time.LoadLocation("Asia/Shanghai"); err == nil {
			harbinLoc = loc
			return
		}
		harbinLoc = time.FixedZone("Asia/Shanghai", 8*3600)
	})
	return harbinLoc
}

// LightPhase 描述当前天空光照阶段。
type LightPhase uint8

const (
	LightDawn LightPhase = iota
	LightDay
	LightDusk
	LightNight
)

// SkyPosition 表示天体在观测者地平坐标系下的高度角与方位角（单位：度，正北 0° 顺时针）。
type SkyPosition struct {
	Altitude float32
	Azimuth  float32
}

// Interpolate 在两个天体位置之间按最短方位角路径线性插值。
func (p SkyPosition) Interpolate(other SkyPosition, t float32) SkyPosition {
	return SkyPosition{
		Altitude: p.Altitude + (other.Altitude-p.Altitude)*t,
		Azimuth:  angleBetween(p.Azimuth, other.Azimuth, t),
	}
}

func angleBetween(start, end, t float32) float32 {
	delta := float32(math.Mod(math.Mod(float64(end-start+540), 360)+360, 360) - 180)
	return float32(math.Mod(float64(start+delta*t+360), 360))
}

// DailyEvents 缓存单日哈尔滨日出/正午/日落与对应方位角。
type DailyEvents struct {
	Date           academic.Date
	Sunrise        time.Time
	Noon           time.Time
	Sunset         time.Time
	SunriseAzimuth float32
	SunsetAzimuth  float32
}

// CelestialState 描述某一时刻哈尔滨天空的太阳、月亮及月相状态（与 Android CelestialState 对齐）。
type CelestialState struct {
	Sun       SkyPosition
	Moon      SkyPosition
	Fraction  float32 // 月相亮面比例 [0, 1]
	LimbAngle float32 // 月相明暗界线倾角（度）
	Morning   bool
	SolarX    float32 // 太阳在风景画中的归一化水平位置 [0.48, 0.86]
}

// Darkness 返回昼夜暗度 [0=白昼, 1=深夜]。
func (c CelestialState) Darkness() float32 {
	return Fade(c.Sun.Altitude, -12, 15)
}

// BlueHour 返回蓝调时刻权重 [0, 1]。
func (c CelestialState) BlueHour() float32 {
	return Fade(c.Sun.Altitude, -12, -6)
}

// Twilight 返回暮光/曙光权重 [0, 1]。
func (c CelestialState) Twilight() float32 {
	return Fade(c.Sun.Altitude, -6, -0.833)
}

// Stars 返回星空可见度 [0, 1]。
func (c CelestialState) Stars() float32 {
	return 0.56*c.BlueHour() + 0.44*c.Twilight()
}

// Day 返回白昼光照权重 [0, 1]。
func (c CelestialState) Day() float32 {
	return 1 - Fade(c.Sun.Altitude, 0, 15)
}

// Moonlight 返回月光照亮强度 [0, 1]。
func (c CelestialState) Moonlight() float32 {
	return c.Fraction * (1 - Fade(c.Moon.Altitude, 0, 6)) * c.Darkness()
}

// LightPhase 返回当前离散光照阶段。
func (c CelestialState) LightPhase() LightPhase {
	switch {
	case c.Sun.Altitude <= -12:
		return LightNight
	case c.Sun.Altitude >= 15:
		return LightDay
	case c.Morning:
		return LightDawn
	default:
		return LightDusk
	}
}

// Interpolate 在两个天体观测快照间平滑插值。
func (c CelestialState) Interpolate(other CelestialState, t float32) CelestialState {
	return CelestialState{
		Sun:       c.Sun.Interpolate(other.Sun, t),
		Moon:      c.Moon.Interpolate(other.Moon, t),
		Fraction:  c.Fraction + (other.Fraction-c.Fraction)*t,
		LimbAngle: angleBetween(c.LimbAngle, other.LimbAngle, t),
		Morning:   other.Morning,
		SolarX:    c.SolarX + (other.SolarX-c.SolarX)*t,
	}
}

var (
	dailyEventsMu    sync.Mutex
	cachedDailyEvent *DailyEvents
)

// HarbinDailyEvents 返回指定公历日期的哈尔滨日出/正午/日落信息（带单日缓存）。
func HarbinDailyEvents(date academic.Date) DailyEvents {
	dailyEventsMu.Lock()
	if cachedDailyEvent != nil && cachedDailyEvent.Date == date {
		ev := *cachedDailyEvent
		dailyEventsMu.Unlock()
		return ev
	}
	dailyEventsMu.Unlock()

	loc := HarbinLocation()
	midnight := time.Date(date.Year, time.Month(date.Month), date.Day, 0, 0, 0, 0, loc)

	// 以 6 分钟步长粗扫全天，定位太阳真高度角峰值（正午）以及 -0.833° 日出/日落穿越区间，再二分精修至 1 秒内。
	const step = 6 * time.Minute
	const totalSteps = 240
	const horizon = -0.833

	bestNoon := midnight.Add(12 * time.Hour)
	bestAlt := -90.0
	var riseLo, riseHi, setLo, setHi time.Time
	hasRise, hasSet := false, false

	prevT := midnight
	prevAlt, _ := sunPositionAt(prevT, HarbinLat, HarbinLon)
	if prevAlt > bestAlt {
		bestAlt = prevAlt
		bestNoon = prevT
	}
	for i := 1; i <= totalSteps; i++ {
		curT := midnight.Add(time.Duration(i) * step)
		curAlt, _ := sunPositionAt(curT, HarbinLat, HarbinLon)
		if curAlt > bestAlt {
			bestAlt = curAlt
			bestNoon = curT
		}
		if !hasRise && prevAlt < horizon && curAlt >= horizon {
			riseLo, riseHi, hasRise = prevT, curT, true
		}
		if !hasSet && prevAlt >= horizon && curAlt < horizon {
			setLo, setHi, hasSet = prevT, curT, true
		}
		prevT, prevAlt = curT, curAlt
	}

	// 黄金分割精修太阳正午时刻
	noonLo := bestNoon.Add(-step)
	noonHi := bestNoon.Add(step)
	for range 18 {
		m1 := noonLo.Add(noonHi.Sub(noonLo) / 3)
		m2 := noonHi.Add(-noonHi.Sub(noonLo) / 3)
		a1, _ := sunPositionAt(m1, HarbinLat, HarbinLon)
		a2, _ := sunPositionAt(m2, HarbinLat, HarbinLon)
		if a1 < a2 {
			noonLo = m1
		} else {
			noonHi = m2
		}
	}
	noon := noonLo.Add(noonHi.Sub(noonLo) / 2)

	rise := midnight.Add(6 * time.Hour)
	if hasRise {
		rise = bisectHorizon(riseLo, riseHi, horizon, true)
	}
	set := midnight.Add(18 * time.Hour)
	if hasSet {
		set = bisectHorizon(setLo, setHi, horizon, false)
	}

	_, riseAz := sunPositionAt(rise, HarbinLat, HarbinLon)
	_, setAz := sunPositionAt(set, HarbinLat, HarbinLon)

	ev := DailyEvents{
		Date:           date,
		Sunrise:        rise,
		Noon:           noon,
		Sunset:         set,
		SunriseAzimuth: float32(riseAz),
		SunsetAzimuth:  float32(setAz),
	}

	dailyEventsMu.Lock()
	cachedDailyEvent = &ev
	dailyEventsMu.Unlock()
	return ev
}

func bisectHorizon(lo, hi time.Time, target float64, rising bool) time.Time {
	for range 16 {
		mid := lo.Add(hi.Sub(lo) / 2)
		alt, _ := sunPositionAt(mid, HarbinLat, HarbinLon)
		if rising {
			if alt < target {
				lo = mid
			} else {
				hi = mid
			}
		} else {
			if alt >= target {
				lo = mid
			} else {
				hi = mid
			}
		}
	}
	return lo.Add(hi.Sub(lo) / 2)
}

// HarbinCelestialAt 计算给定时刻哈尔滨的太阳、月亮位置与月相状态。
func HarbinCelestialAt(instant time.Time) CelestialState {
	local := instant.In(HarbinLocation())
	date := academic.Date{Year: local.Year(), Month: int(local.Month()), Day: local.Day()}
	events := HarbinDailyEvents(date)

	sunAlt, sunAz := sunPositionAt(local, HarbinLat, HarbinLon)
	moonAlt, moonAz, fraction, limbAngle := moonStateAt(local, HarbinLat, HarbinLon)

	bearing := float32(sunAz)
	morning := local.Before(events.Noon)
	var solarX float32
	if morning {
		denom := 180 - events.SunriseAzimuth
		if math.Abs(float64(denom)) < 1e-3 {
			denom = 60
		}
		solarX = 0.69 - 0.21*(180-bearing)/denom
	} else {
		denom := events.SunsetAzimuth - 180
		if math.Abs(float64(denom)) < 1e-3 {
			denom = 60
		}
		solarX = 0.69 + 0.17*(bearing-180)/denom
	}
	solarX = clamp32(solarX, 0.48, 0.86)

	return CelestialState{
		Sun:       SkyPosition{Altitude: float32(sunAlt), Azimuth: float32(sunAz)},
		Moon:      SkyPosition{Altitude: float32(moonAlt), Azimuth: float32(moonAz)},
		Fraction:  clamp32(float32(fraction), 0, 1),
		LimbAngle: float32(limbAngle),
		Morning:   morning,
		SolarX:    solarX,
	}
}

const (
	deg2rad = math.Pi / 180.0
	rad2deg = 180.0 / math.Pi
	obliq   = 23.4397 * deg2rad
)

func daysSinceJ2000(t time.Time) float64 {
	return float64(t.UTC().UnixNano())/86400e9 - 10957.5
}

func sunEquatorial(d float64) (ra, dec float64) {
	m := deg2rad * (357.5291 + 0.98560028*d)
	c := deg2rad * (1.9148*math.Sin(m) + 0.02*math.Sin(2*m) + 0.0003*math.Sin(3*m))
	p := deg2rad * 102.9372
	l := m + c + p + math.Pi
	ra = math.Atan2(math.Sin(l)*math.Cos(obliq), math.Cos(l))
	dec = math.Asin(math.Sin(obliq) * math.Sin(l))
	return ra, dec
}

func moonEquatorial(d float64) (ra, dec, distKm float64) {
	l0 := deg2rad * (218.316 + 13.176396*d)
	m := deg2rad * (134.963 + 13.064993*d)
	f := deg2rad * (93.272 + 13.229350*d)
	l := l0 + deg2rad*6.289*math.Sin(m)
	b := deg2rad * 5.128 * math.Sin(f)
	distKm = 385001.0 - 20905.0*math.Cos(m)
	ra = math.Atan2(math.Sin(l)*math.Cos(obliq)-math.Tan(b)*math.Sin(obliq), math.Cos(l))
	dec = math.Asin(math.Sin(b)*math.Cos(obliq) + math.Cos(b)*math.Sin(obliq)*math.Sin(l))
	return ra, dec, distKm
}

func siderealTime(d, lonRad float64) float64 {
	return deg2rad*(280.16+360.9856235*d) + lonRad
}

func horizontalCoords(h, phi, dec float64) (altRad, azDeg float64) {
	altRad = math.Asin(clamp64(math.Sin(phi)*math.Sin(dec)+math.Cos(phi)*math.Cos(dec)*math.Cos(h), -1, 1))
	azFromSouth := math.Atan2(math.Sin(h), math.Cos(h)*math.Sin(phi)-math.Tan(dec)*math.Cos(phi))
	azDeg = math.Mod(azFromSouth*rad2deg+180.0+360.0, 360.0)
	return altRad, azDeg
}

func astroRefraction(altRad float64) float64 {
	if altRad < 0 {
		altRad = 0
	}
	return 0.0002967 / math.Tan(altRad+0.00312536/(altRad+0.08901179))
}

func sunPositionAt(t time.Time, latDeg, lonDeg float64) (trueAltDeg, azDeg float64) {
	d := daysSinceJ2000(t)
	phi := latDeg * deg2rad
	lon := lonDeg * deg2rad
	ra, dec := sunEquatorial(d)
	h := siderealTime(d, lon) - ra
	altRad, az := horizontalCoords(h, phi, dec)
	return altRad * rad2deg, az
}

func moonStateAt(t time.Time, latDeg, lonDeg float64) (altDeg, azDeg, fraction, limbAngleDeg float64) {
	d := daysSinceJ2000(t)
	phi := latDeg * deg2rad
	lon := lonDeg * deg2rad
	sRa, sDec := sunEquatorial(d)
	mRa, mDec, mDist := moonEquatorial(d)

	h := siderealTime(d, lon) - mRa
	trueAltRad, az := horizontalCoords(h, phi, mDec)

	// 地心高度角转换为观测者本地高度角（视差修正），再叠加标准大气折射。
	localAltRad := math.Atan2(math.Sin(trueAltRad)-6371.0/mDist, math.Cos(trueAltRad))
	refractedAlt := localAltRad + astroRefraction(localAltRad)

	// 视差角（parallactic angle）与月相明暗界线倾角。
	pa := math.Atan2(math.Sin(h), math.Tan(phi)*math.Cos(mDec)-math.Sin(mDec)*math.Cos(h))
	cosPhi := clamp64(math.Sin(sDec)*math.Sin(mDec)+math.Cos(sDec)*math.Cos(mDec)*math.Cos(sRa-mRa), -1, 1)
	angPhi := math.Acos(cosPhi)
	const sunDistKm = 149598000.0
	inc := math.Atan2(sunDistKm*math.Sin(angPhi), mDist-sunDistKm*math.Cos(angPhi))
	fraction = (1.0 + math.Cos(inc)) * 0.5
	illumAngle := math.Atan2(
		math.Cos(sDec)*math.Sin(sRa-mRa),
		math.Sin(sDec)*math.Cos(mDec)-math.Cos(sDec)*math.Sin(mDec)*math.Cos(sRa-mRa),
	)
	limbAngleDeg = (pa-illumAngle)*rad2deg - 90.0

	return refractedAlt * rad2deg, az, fraction, limbAngleDeg
}

func clamp32(v, lo, hi float32) float32 {
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
}

func clamp64(v, lo, hi float64) float64 {
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
}
