package app

import (
	"image"
	"image/color"
	"math"

	"golang.org/x/image/draw"
)

// MattingStrength 表示桌面端本地抠图强度档位。
type MattingStrength int

const (
	MattingSoft MattingStrength = iota
	MattingBalanced
	MattingStrong
)

func (m MattingStrength) Label() string {
	switch m {
	case MattingSoft:
		return "柔和"
	case MattingStrong:
		return "强力"
	default:
		return "标准"
	}
}

// HasTransparentPixels 检测图像是否包含明显透明像素。
func HasTransparentPixels(img image.Image) bool {
	if img == nil {
		return false
	}
	b := img.Bounds()
	w, h := b.Dx(), b.Dy()
	if w <= 0 || h <= 0 {
		return false
	}
	stepX := max(1, w/64)
	stepY := max(1, h/64)
	for y := b.Min.Y; y < b.Max.Y; y += stepY {
		for x := b.Min.X; x < b.Max.X; x += stepX {
			_, _, _, a := img.At(x, y).RGBA()
			if (a >> 8) < 250 {
				return true
			}
		}
	}
	corners := [4]image.Point{
		{b.Min.X, b.Min.Y}, {b.Max.X - 1, b.Min.Y},
		{b.Min.X, b.Max.Y - 1}, {b.Max.X - 1, b.Max.Y - 1},
	}
	for _, pt := range corners {
		_, _, _, a := img.At(pt.X, pt.Y).RGBA()
		if (a >> 8) < 250 {
			return true
		}
	}
	return false
}

// RemoveAvatarBackground 纯本地离线抠图（CIE Lab 边缘聚类 + 多源测地距离 + Guided Filter 边缘柔化 + 溢色去边）。
func RemoveAvatarBackground(src image.Image, strength MattingStrength) (*image.NRGBA, bool) {
	if src == nil {
		return nil, false
	}
	b := src.Bounds()
	w, h := b.Dx(), b.Dy()
	if w <= 0 || h <= 0 {
		return nil, false
	}
	orig := image.NewNRGBA(image.Rect(0, 0, w, h))
	draw.Draw(orig, orig.Bounds(), src, b.Min, draw.Src)

	transparent := 0
	for i := 3; i < len(orig.Pix); i += 4 {
		if orig.Pix[i] < 245 {
			transparent++
		}
	}
	if float64(transparent)/float64(w*h) > 0.03 {
		return orig, true
	}

	const workMax = 320
	workW, workH := w, h
	var work *image.NRGBA
	if max(w, h) > workMax {
		scale := float64(workMax) / float64(max(w, h))
		workW = max(16, int(math.Round(float64(w)*scale)))
		workH = max(16, int(math.Round(float64(h)*scale)))
		work = image.NewNRGBA(image.Rect(0, 0, workW, workH))
		draw.BiLinear.Scale(work, work.Bounds(), orig, orig.Bounds(), draw.Src, nil)
	} else {
		work = orig
	}

	alphaWork, bgRGB := computeMatteNRGBA(work.Pix, workW, workH, strength)
	var fullAlpha []byte
	if workW == w && workH == h {
		fullAlpha = alphaWork
	} else {
		fullAlpha = upsampleAlpha(alphaWork, workW, workH, w, h)
	}

	out := image.NewNRGBA(image.Rect(0, 0, w, h))
	bgR, bgG, bgB := float32(bgRGB[0]), float32(bgRGB[1]), float32(bgRGB[2])
	for i := 0; i < w*h; i++ {
		aInt := int(fullAlpha[i])
		off := i * 4
		if aInt <= 2 {
			continue
		}
		r, g, bl := orig.Pix[off], orig.Pix[off+1], orig.Pix[off+2]
		if aInt >= 248 {
			out.Pix[off], out.Pix[off+1], out.Pix[off+2], out.Pix[off+3] = r, g, bl, 255
			continue
		}
		a := float32(aInt) / 255
		denom := max(a, float32(0.25))
		blend := 0.68 * (1 - a)
		dr := clampByte((float32(r) - (1-a)*bgR) / denom)
		dg := clampByte((float32(g) - (1-a)*bgG) / denom)
		db := clampByte((float32(bl) - (1-a)*bgB) / denom)
		out.Pix[off] = clampByte(float32(r)*(1-blend) + float32(dr)*blend)
		out.Pix[off+1] = clampByte(float32(g)*(1-blend) + float32(dg)*blend)
		out.Pix[off+2] = clampByte(float32(bl)*(1-blend) + float32(db)*blend)
		out.Pix[off+3] = byte(aInt)
	}
	return out, false
}

var mattingSrgbLut = func() [256]float32 {
	var lut [256]float32
	for i := range 256 {
		c := float64(i) / 255
		if c <= 0.04045 {
			lut[i] = float32(c / 12.92)
		} else {
			lut[i] = float32(math.Pow((c+0.055)/1.055, 2.4))
		}
	}
	return lut
}()

func labF(t float32) float32 {
	if t > 0.008856 {
		return float32(math.Cbrt(float64(t)))
	}
	return 7.787*t + 16.0/116.0
}

func rgbToLab(r, g, b byte) (l, a, bb float32) {
	rl, gl, bl := mattingSrgbLut[r], mattingSrgbLut[g], mattingSrgbLut[b]
	x := (0.4124564*rl + 0.3575761*gl + 0.1804375*bl) / 0.95047
	y := 0.2126729*rl + 0.7151522*gl + 0.0721750*bl
	z := (0.0193339*rl + 0.1191920*gl + 0.9503041*bl) / 1.08883
	fx, fy, fz := labF(x), labF(y), labF(z)
	return 116*fy - 16, 500 * (fx - fy), 200 * (fy - fz)
}

func labDist(l1, a1, b1, l2, a2, b2 float32) float32 {
	dl, da, db := l1-l2, a1-a2, b1-b2
	return float32(math.Sqrt(float64(dl*dl + da*da + db*db)))
}

func clampByte(v float32) byte {
	if v <= 0 {
		return 0
	}
	if v >= 255 {
		return 255
	}
	return byte(v + 0.5)
}

func computeMatteNRGBA(pix []byte, w, h int, strength MattingStrength) ([]byte, [3]byte) {
	n := w * h
	lArr := make([]float32, n)
	aArr := make([]float32, n)
	bArr := make([]float32, n)
	gray := make([]float32, n)
	for i := range n {
		off := i * 4
		r, g, b := pix[off], pix[off+1], pix[off+2]
		gray[i] = (0.299*float32(r) + 0.587*float32(g) + 0.114*float32(b)) / 255
		lArr[i], aArr[i], bArr[i] = rgbToLab(r, g, b)
	}

	grad := make([]float32, n)
	for y := 1; y < h-1; y++ {
		row, up, dn := y*w, (y-1)*w, (y+1)*w
		for x := 1; x < w-1; x++ {
			gxL := (lArr[up+x+1] + 2*lArr[row+x+1] + lArr[dn+x+1]) - (lArr[up+x-1] + 2*lArr[row+x-1] + lArr[dn+x-1])
			gyL := (lArr[dn+x-1] + 2*lArr[dn+x] + lArr[dn+x+1]) - (lArr[up+x-1] + 2*lArr[up+x] + lArr[up+x+1])
			gxA := (aArr[row+x+1] - aArr[row+x-1]) * 2
			gyA := (aArr[dn+x] - aArr[up+x]) * 2
			gxB := (bArr[row+x+1] - bArr[row+x-1]) * 2
			gyB := (bArr[dn+x] - bArr[up+x]) * 2
			gL := float32(math.Sqrt(float64(gxL*gxL+gyL*gyL))) * 0.25
			gC := float32(math.Sqrt(float64(gxA*gxA+gyA*gyA+gxB*gxB+gyB*gyB))) * 0.35
			grad[row+x] = gL + gC
		}
	}

	// 边缘多聚类背景建模
	type sample struct {
		idx int
		wt  float32
	}
	samples := make([]sample, 0, min(600, (w+h)*3))
	stepX := max(1, w/64)
	stepY := max(1, h/64)
	for x := 0; x < w; x += stepX {
		samples = append(samples, sample{x, 2.2})
		if h > 3 {
			samples = append(samples, sample{2*w + x, 1.4})
		}
		samples = append(samples, sample{(h-1)*w + x, 0.7})
	}
	for y := 0; y < h; y += stepY {
		samples = append(samples, sample{y * w, 2.0})
		samples = append(samples, sample{y*w + w - 1, 2.0})
	}
	const k = 4
	var cL, cA, cB [k]float32
	inits := [k]int{0, w - 1, (h / 3) * w, (h/3)*w + w - 1}
	for c := range k {
		idx := max(0, min(n-1, inits[c]))
		cL[c], cA[c], cB[c] = lArr[idx], aArr[idx], bArr[idx]
	}
	assign := make([]int, len(samples))
	var sumW, sumL, sumA, sumB [k]float32
	for range 8 {
		sumW, sumL, sumA, sumB = [k]float32{}, [k]float32{}, [k]float32{}, [k]float32{}
		for si, sp := range samples {
			bestC := 0
			bestD := float32(math.MaxFloat32)
			for c := range k {
				d := labDist(lArr[sp.idx], aArr[sp.idx], bArr[sp.idx], cL[c], cA[c], cB[c])
				if d < bestD {
					bestD, bestC = d, c
				}
			}
			assign[si] = bestC
			sumW[bestC] += sp.wt
			sumL[bestC] += lArr[sp.idx] * sp.wt
			sumA[bestC] += aArr[sp.idx] * sp.wt
			sumB[bestC] += bArr[sp.idx] * sp.wt
		}
		for c := range k {
			if sumW[c] > 0 {
				cL[c], cA[c], cB[c] = sumL[c]/sumW[c], sumA[c]/sumW[c], sumB[c]/sumW[c]
			}
		}
	}
	totalW := float32(1)
	if s := sumW[0] + sumW[1] + sumW[2] + sumW[3]; s > 1 {
		totalW = s
	}
	domC := 0
	for c := 1; c < k; c++ {
		if sumW[c] > sumW[domC] {
			domC = c
		}
	}
	var rAcc, gAcc, bAcc, domW float32
	for si, sp := range samples {
		if assign[si] == domC {
			off := sp.idx * 4
			rAcc += float32(pix[off]) * sp.wt
			gAcc += float32(pix[off+1]) * sp.wt
			bAcc += float32(pix[off+2]) * sp.wt
			domW += sp.wt
		}
	}
	domRGB := [3]byte{pix[0], pix[1], pix[2]}
	if domW > 0 {
		domRGB = [3]byte{clampByte(rAcc / domW), clampByte(gAcc / domW), clampByte(bAcc / domW)}
	}
	var keepL, keepA, keepB []float32
	for c := range k {
		if c == domC || sumW[c]/totalW >= 0.10 {
			keepL = append(keepL, cL[c])
			keepA = append(keepA, cA[c])
			keepB = append(keepB, cB[c])
		}
	}
	bgDist := make([]float32, n)
	for i := range n {
		best := float32(math.MaxFloat32)
		for c := range keepL {
			if d := labDist(lArr[i], aArr[i], bArr[i], keepL[c], keepA[c], keepB[c]); d < best {
				best = d
			}
		}
		bgDist[i] = best
	}

	edgeWeight, seedLimit, geoScale := float32(2.0), float32(26), float32(1.0)
	switch strength {
	case MattingSoft:
		edgeWeight, seedLimit, geoScale = 2.6, 20, 0.78
	case MattingStrong:
		edgeWeight, seedLimit, geoScale = 1.45, 34, 1.32
	}

	geo := mattingGeodesic(lArr, aArr, bArr, grad, bgDist, w, h, edgeWeight, seedLimit)
	thresh := estimateMatteThreshold(geo, w, h, geoScale)
	fg := make([]bool, n)
	fgCount := 0
	for i, d := range geo {
		if d >= thresh {
			fg[i] = true
			fgCount++
		}
	}
	if float32(fgCount) < float32(n)*0.03 {
		for i, d := range geo {
			fg[i] = d >= thresh*0.55
		}
	}

	// 平滑 + 主前景连通域保留
	next := make([]bool, n)
	for range 2 {
		copy(next, fg)
		for y := 1; y < h-1; y++ {
			row := y * w
			for x := 1; x < w-1; x++ {
				cnt := 0
				for dy := -1; dy <= 1; dy++ {
					nr := (y + dy) * w
					for dx := -1; dx <= 1; dx++ {
						if (dx != 0 || dy != 0) && fg[nr+x+dx] {
							cnt++
						}
					}
				}
				switch {
				case cnt >= 6:
					next[row+x] = true
				case cnt <= 2:
					next[row+x] = false
				}
			}
		}
		copy(fg, next)
	}
	keepMainComponents(fg, w, h)

	soft := make([]float32, n)
	band := max(float32(8), thresh*0.22)
	for i := range n {
		if fg[i] {
			m := clamp01F32((geo[i] - thresh) / band)
			soft[i] = 0.55 + 0.45*m
		} else {
			m := clamp01F32((thresh - geo[i]) / band)
			soft[i] = (1 - m) * 0.35
		}
	}
	guided := fastGuidedFilter(gray, soft, w, h, 3, 0.0045)
	alpha := make([]byte, n)
	for i, v := range guided {
		var r float32
		switch {
		case v <= 0.16:
			r = 0
		case v >= 0.84:
			r = 1
		default:
			t := (v - 0.16) / (0.84 - 0.16)
			r = t * t * (3 - 2*t)
		}
		alpha[i] = clampByte(r * 255)
	}
	return alpha, domRGB
}

type minHeap struct {
	nodes []int
	keys  []float32
}

func (h *minHeap) push(node int, key float32) {
	h.nodes = append(h.nodes, node)
	h.keys = append(h.keys, key)
	for i := len(h.nodes) - 1; i > 0; {
		p := (i - 1) >> 1
		if h.keys[p] <= h.keys[i] {
			break
		}
		h.nodes[i], h.nodes[p] = h.nodes[p], h.nodes[i]
		h.keys[i], h.keys[p] = h.keys[p], h.keys[i]
		i = p
	}
}

func (h *minHeap) pop() (int, float32) {
	n, k := h.nodes[0], h.keys[0]
	last := len(h.nodes) - 1
	h.nodes[0], h.keys[0] = h.nodes[last], h.keys[last]
	h.nodes, h.keys = h.nodes[:last], h.keys[:last]
	for i := 0; ; {
		l := i*2 + 1
		if l >= len(h.nodes) {
			break
		}
		s := l
		if r := l + 1; r < len(h.nodes) && h.keys[r] < h.keys[l] {
			s = r
		}
		if h.keys[i] <= h.keys[s] {
			break
		}
		h.nodes[i], h.nodes[s] = h.nodes[s], h.nodes[i]
		h.keys[i], h.keys[s] = h.keys[s], h.keys[i]
		i = s
	}
	return n, k
}

func mattingGeodesic(lArr, aArr, bArr, grad, bgDist []float32, w, h int, edgeW, seedLimit float32) []float32 {
	n := w * h
	dist := make([]float32, n)
	for i := range dist {
		dist[i] = math.MaxFloat32
	}
	hp := minHeap{nodes: make([]int, 0, n/2), keys: make([]float32, 0, n/2)}
	seed := func(idx int, limit float32) {
		if d := bgDist[idx]; d <= limit {
			c := d * 0.25
			if c < dist[idx] {
				dist[idx] = c
				hp.push(idx, c)
			}
		}
	}
	for x := range w {
		seed(x, seedLimit)
		seed((h-1)*w+x, seedLimit*0.72)
	}
	for y := range h {
		seed(y*w, seedLimit)
		seed(y*w+w-1, seedLimit)
	}
	if len(hp.nodes) == 0 {
		for _, c := range [4]int{0, w - 1, (h - 1) * w, n - 1} {
			dist[c] = 0
			hp.push(c, 0)
		}
	}
	dx := [8]int{-1, 1, 0, 0, -1, 1, -1, 1}
	dy := [8]int{0, 0, -1, 1, -1, -1, 1, 1}
	mul := [8]float32{1, 1, 1, 1, 1.414, 1.414, 1.414, 1.414}
	for len(hp.nodes) > 0 {
		u, du := hp.pop()
		if du > dist[u]+1e-4 {
			continue
		}
		ux, uy := u%w, u/w
		ul, ua, ub := lArr[u], aArr[u], bArr[u]
		for d := range 8 {
			vx, vy := ux+dx[d], uy+dy[d]
			if vx < 0 || vx >= w || vy < 0 || vy >= h {
				continue
			}
			v := vy*w + vx
			step := (labDist(ul, ua, ub, lArr[v], aArr[v], bArr[v])*1.1 + grad[v]*edgeW + bgDist[v]*0.16) * mul[d]
			if next := du + step; next < dist[v] {
				dist[v] = next
				hp.push(v, next)
			}
		}
	}
	return dist
}

func estimateMatteThreshold(geo []float32, w, h int, geoScale float32) float32 {
	x0, x1 := int(float32(w)*0.28), max(1, int(float32(w)*0.72))
	y0, y1 := int(float32(h)*0.22), max(1, int(float32(h)*0.78))
	center := make([]float32, 0, (x1-x0)*(y1-y0))
	for y := y0; y < y1; y++ {
		for x := x0; x < x1; x++ {
			center = append(center, geo[y*w+x])
		}
	}
	if len(center) == 0 {
		return 45 * geoScale
	}
	quickSortF32(center)
	med := center[len(center)/2]
	p75 := center[(len(center)*3)/4]
	maxVal := max(float32(50), min(p75*1.5, 360))
	const bins = 64
	var hist [bins]int
	for _, v := range geo {
		b := int(v / maxVal * (bins - 1))
		b = max(0, min(bins-1, b))
		hist[b]++
	}
	var sumAll float64
	for b := range bins {
		sumAll += float64(b * hist[b])
	}
	wB, bestBin := 0, bins/3
	var sumB, maxVar float64
	total := len(geo)
	for b := range bins - 1 {
		wB += hist[b]
		if wB == 0 {
			continue
		}
		wF := total - wB
		if wF == 0 {
			break
		}
		sumB += float64(b * hist[b])
		mB := sumB / float64(wB)
		mF := (sumAll - sumB) / float64(wF)
		diff := mB - mF
		if between := float64(wB) * float64(wF) * diff * diff; between > maxVar {
			maxVar, bestBin = between, b
		}
	}
	otsu := (float32(bestBin) + 0.5) / bins * maxVal
	blended := otsu
	if med > 45 && med*0.62 < blended {
		blended = med * 0.62
	}
	return max(float32(22), min(float32(190), blended*geoScale))
}

func quickSortF32(a []float32) {
	if len(a) < 2 {
		return
	}
	p := a[len(a)/2]
	i, j := 0, len(a)-1
	for i <= j {
		for a[i] < p {
			i++
		}
		for a[j] > p {
			j--
		}
		if i <= j {
			a[i], a[j] = a[j], a[i]
			i++
			j--
		}
	}
	if j > 0 {
		quickSortF32(a[:j+1])
	}
	if i < len(a)-1 {
		quickSortF32(a[i:])
	}
}

func keepMainComponents(fg []bool, w, h int) {
	n := w * h
	labels := make([]int, n)
	queue := make([]int, n)
	sizes := []int{0}
	nextLabel, maxSize := 1, 0
	for start := range n {
		if !fg[start] || labels[start] != 0 {
			continue
		}
		lbl := nextLabel
		nextLabel++
		head, tail := 0, 0
		queue[tail] = start
		tail++
		labels[start] = lbl
		for head < tail {
			u := queue[head]
			head++
			ux, uy := u%w, u/w
			if ux > 0 && fg[u-1] && labels[u-1] == 0 {
				labels[u-1] = lbl
				queue[tail] = u - 1
				tail++
			}
			if ux+1 < w && fg[u+1] && labels[u+1] == 0 {
				labels[u+1] = lbl
				queue[tail] = u + 1
				tail++
			}
			if uy > 0 && fg[u-w] && labels[u-w] == 0 {
				labels[u-w] = lbl
				queue[tail] = u - w
				tail++
			}
			if uy+1 < h && fg[u+w] && labels[u+w] == 0 {
				labels[u+w] = lbl
				queue[tail] = u + w
				tail++
			}
		}
		sizes = append(sizes, tail)
		if tail > maxSize {
			maxSize = tail
		}
	}
	if maxSize == 0 {
		return
	}
	minKeep := max(int(float32(maxSize)*0.04), int(float32(n)*0.003))
	for i, lbl := range labels {
		if lbl != 0 && sizes[lbl] < minKeep {
			fg[i] = false
		}
	}
}

func fastGuidedFilter(guide, src []float32, w, h, r int, eps float32) []float32 {
	n := w * h
	meanI := boxFilterF32(guide, w, h, r)
	meanP := boxFilterF32(src, w, h, r)
	ii := make([]float32, n)
	ip := make([]float32, n)
	for i := range n {
		ii[i] = guide[i] * guide[i]
		ip[i] = guide[i] * src[i]
	}
	meanII := boxFilterF32(ii, w, h, r)
	meanIP := boxFilterF32(ip, w, h, r)
	a := make([]float32, n)
	b := make([]float32, n)
	for i := range n {
		vI := max(float32(0), meanII[i]-meanI[i]*meanI[i])
		ai := (meanIP[i] - meanI[i]*meanP[i]) / (vI + eps)
		a[i] = ai
		b[i] = meanP[i] - ai*meanI[i]
	}
	meanA := boxFilterF32(a, w, h, r)
	meanB := boxFilterF32(b, w, h, r)
	out := make([]float32, n)
	for i := range n {
		out[i] = clamp01F32(meanA[i]*guide[i] + meanB[i])
	}
	return out
}

func boxFilterF32(src []float32, w, h, r int) []float32 {
	temp := make([]float32, w*h)
	out := make([]float32, w*h)
	for y := range h {
		row := y * w
		var acc float32
		cnt := 0
		for x := 0; x <= min(r, w-1); x++ {
			acc += src[row+x]
			cnt++
		}
		for x := range w {
			temp[row+x] = acc / float32(cnt)
			if rx := x - r; rx >= 0 {
				acc -= src[row+rx]
				cnt--
			}
			if ax := x + r + 1; ax < w {
				acc += src[row+ax]
				cnt++
			}
		}
	}
	for x := range w {
		var acc float32
		cnt := 0
		for y := 0; y <= min(r, h-1); y++ {
			acc += temp[y*w+x]
			cnt++
		}
		for y := range h {
			out[y*w+x] = acc / float32(cnt)
			if ry := y - r; ry >= 0 {
				acc -= temp[ry*w+x]
				cnt--
			}
			if ay := y + r + 1; ay < h {
				acc += temp[ay*w+x]
				cnt++
			}
		}
	}
	return out
}

func upsampleAlpha(src []byte, sw, sh, dw, dh int) []byte {
	dst := make([]byte, dw*dh)
	sx := float32(sw) / float32(dw)
	sy := float32(sh) / float32(dh)
	for y := range dh {
		fy := (float32(y)+0.5)*sy - 0.5
		y0 := max(0, min(sh-1, int(math.Floor(float64(fy)))))
		y1 := min(sh-1, y0+1)
		wy := clamp01F32(fy - float32(y0))
		r0, r1, dr := y0*sw, y1*sw, y*dw
		for x := range dw {
			fx := (float32(x)+0.5)*sx - 0.5
			x0 := max(0, min(sw-1, int(math.Floor(float64(fx)))))
			x1 := min(sw-1, x0+1)
			wx := clamp01F32(fx - float32(x0))
			top := float32(src[r0+x0]) + (float32(src[r0+x1])-float32(src[r0+x0]))*wx
			bot := float32(src[r1+x0]) + (float32(src[r1+x1])-float32(src[r1+x0]))*wx
			dst[dr+x] = clampByte(top + (bot-top)*wy)
		}
	}
	return dst
}

func clamp01F32(v float32) float32 {
	if v < 0 {
		return 0
	}
	if v > 1 {
		return 1
	}
	return v
}

// Keep unused color import guard away.
var _ color.Color
