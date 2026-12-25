import SwiftUI
import UIKit

/// 原生 SwiftUI Canvas 风景层：对齐 Android `ScenicLandscape.kt`，
/// 随季节、时辰、节日与寒暑假动态呈现天空、星空、日月光晕、山脊、湖面倒影、校园剪影、冬日小屋与飘雪，
/// 并将节日/寒暑假吉祥物叠在风景右侧且避免遮挡下方课程预告区域。
struct ScenicLandscapeView: View {
    var date: Date = Date()
    var festival: FestivalInfo? = nil
    var vacation: VacationKind? = nil
    var isDark: Bool = false
    var mascotBottomPadding: CGFloat = 152
    var mascotTrailingPadding: CGFloat = 18

    private enum Season { case spring, summer, autumn, winter }

    private var season: Season {
        let m = Calendar.current.component(.month, from: date)
        switch m {
        case 3...5: return .spring
        case 6...8: return .summer
        case 9...11: return .autumn
        default: return .winter
        }
    }

    private var hourFloat: Double {
        let comps = Calendar.current.dateComponents([.hour, .minute], from: date)
        return Double(comps.hour ?? 12) + Double(comps.minute ?? 0) / 60.0
    }

    /// 0 = full day, 1 = full night
    private var darkness: Double {
        let h = hourFloat
        if h >= 8.0 && h <= 16.5 { return 0.0 }
        if h >= 20.0 || h <= 4.5 { return 1.0 }
        if h > 4.5 && h < 8.0 { return 1.0 - (h - 4.5) / 3.5 }
        return (h - 16.5) / 3.5
    }

    private var isMorning: Bool { hourFloat < 12.0 }

    private var snowEnabled: Bool {
        if let festival { return festival.isWinterSnowSeason }
        if vacation == .winter { return true }
        let m = Calendar.current.component(.month, from: date)
        return m == 11 || m == 12 || m <= 3
    }

    private var palette: (sky: Color, middle: Color, horizon: Color, base: Color, leaves: Color, orb: Color) {
        let daySky: Color = {
            switch season {
            case .spring: return Color(red: 0.40, green: 0.72, blue: 0.79)
            case .summer: return Color(red: 0.21, green: 0.53, blue: 0.79)
            case .autumn: return Color(red: 0.52, green: 0.58, blue: 0.73)
            case .winter: return Color(red: 0.45, green: 0.61, blue: 0.79)
            }
        }()
        let leaves: Color = {
            switch season {
            case .spring: return Color(red: 0.34, green: 0.62, blue: 0.48)
            case .summer: return Color(red: 0.22, green: 0.52, blue: 0.38)
            case .autumn: return Color(red: 0.72, green: 0.42, blue: 0.24)
            case .winter: return Color(red: 0.35, green: 0.46, blue: 0.62)
            }
        }()

        let d = darkness
        let nightTop = Color(red: 0.08, green: 0.13, blue: 0.24)
        let nightMid = Color(red: 0.18, green: 0.24, blue: 0.41)
        let nightHor = Color(red: 0.44, green: 0.46, blue: 0.64)
        let dawnHor = Color(red: 0.99, green: 0.86, blue: 0.72)
        let duskHor = Color(red: 0.98, green: 0.72, blue: 0.49)
        let dayHor = Color(red: 0.84, green: 0.95, blue: 1.00)

        let twilight = isMorning ? dawnHor : duskHor
        let twilightWeight = sin(d * .pi)
        let sky = mix(mix(daySky, nightTop, t: d), isDark ? Color(red: 0.06, green: 0.10, blue: 0.20) : daySky, t: isDark ? 0.22 : 0)
        let middle = mix(mix(daySky, nightMid, t: d), twilight, t: twilightWeight * 0.35)
        let horizon = mix(mix(dayHor, nightHor, t: d), twilight, t: twilightWeight * 0.65)
        let base = Color(red: 0.07, green: 0.12, blue: 0.22)
        let orb = d > 0.55 ? Color(red: 0.96, green: 0.95, blue: 0.85) : Color(red: 1.0, green: 0.92, blue: 0.72)
        return (sky, middle, horizon, base, leaves, orb)
    }

    var body: some View {
        let colors = palette
        let mascotAsset = festival?.mascotAsset ?? vacation?.mascotAsset
        let starsAlpha = max(0, min(1, (darkness - 0.35) / 0.55))

        ZStack(alignment: .bottomTrailing) {
            // 1. Sky + stars + orb + mountains + lake + campus + cabin + snow
            Canvas { ctx, size in
                let w = size.width
                let h = size.height
                guard w > 1, h > 1 else { return }

                // Sky gradient
                let skyRect = CGRect(origin: .zero, size: size)
                ctx.fill(
                    Path(skyRect),
                    with: .linearGradient(
                        Gradient(stops: [
                            .init(color: colors.sky, location: 0.0),
                            .init(color: colors.middle, location: 0.42),
                            .init(color: colors.horizon, location: 0.76),
                            .init(color: colors.base, location: 1.0)
                        ]),
                        startPoint: .zero,
                        endPoint: CGPoint(x: 0, y: h)
                    )
                )

                // Stars & Milky Way at dusk/night
                if starsAlpha > 0.02 {
                    for i in 0..<78 {
                        let sx = pseudoRandom(i * 17 + 3) * w
                        let sy = pseudoRandom(i * 31 + 7) * h * 0.56
                        let r = 0.6 + pseudoRandom(i * 13 + 11) * 1.3
                        let a = starsAlpha * (0.35 + 0.55 * pseudoRandom(i * 23 + 5))
                        let rect = CGRect(x: sx - r, y: sy - r, width: r * 2, height: r * 2)
                        ctx.fill(Path(ellipseIn: rect), with: .color(.white.opacity(a)))
                    }
                }

                // Soft drifting clouds
                for i in 0..<5 {
                    let cx = (0.12 + 0.22 * Double(i)) * w
                    let cy = (0.20 + 0.07 * pseudoRandom(i * 19 + 2)) * h
                    let cw = w * (0.18 + 0.10 * pseudoRandom(i * 7 + 1))
                    let ch = 10 + 8 * pseudoRandom(i * 11 + 4)
                    let rect = CGRect(x: cx - cw / 2, y: cy - ch / 2, width: cw, height: ch)
                    ctx.fill(Path(ellipseIn: rect), with: .color(.white.opacity(0.06 + (1 - starsAlpha) * 0.06)))
                }

                // Sun / Moon orb + glow
                let orbCenter = CGPoint(x: w * (isMorning ? 0.72 : 0.78), y: h * (0.20 + darkness * 0.06))
                let glowRadius = min(w, h) * 0.24
                ctx.fill(
                    Path(ellipseIn: CGRect(x: orbCenter.x - glowRadius, y: orbCenter.y - glowRadius, width: glowRadius * 2, height: glowRadius * 2)),
                    with: .radialGradient(
                        Gradient(colors: [colors.orb.opacity(0.42), colors.orb.opacity(0.0)]),
                        center: orbCenter,
                        startRadius: 2,
                        endRadius: glowRadius
                    )
                )
                let orbR: CGFloat = darkness > 0.55 ? 15 : 18
                ctx.fill(
                    Path(ellipseIn: CGRect(x: orbCenter.x - orbR, y: orbCenter.y - orbR, width: orbR * 2, height: orbR * 2)),
                    with: .color(colors.orb.opacity(0.92))
                )

                // 3 Mountain ridges
                for layer in 0..<3 {
                    let baseRatio = 0.54 + Double(layer) * 0.055
                    var ridge = Path()
                    ridge.move(to: CGPoint(x: 0, y: h))
                    let steps = 48
                    for s in 0...steps {
                        let u = Double(s) / Double(steps)
                        let edge = abs(u - 0.55) * 1.4
                        let wave = 0.032 * sin(u * 11.0 + Double(layer) * 1.9) + 0.015 * sin(u * 27.0 + Double(layer) * 2.7)
                        let y = h * (baseRatio - edge * 0.09 + wave)
                        ridge.addLine(to: CGPoint(x: w * u, y: y))
                    }
                    ridge.addLine(to: CGPoint(x: w, y: h))
                    ridge.closeSubpath()

                    let shade = mix(colors.horizon, layer == 0 ? colors.middle : colors.leaves, t: 0.42 + Double(layer) * 0.18)
                    let topColor = mix(shade, colors.base, t: 0.20 * Double(layer) + darkness * 0.25)
                    ctx.fill(
                        ridge,
                        with: .linearGradient(
                            Gradient(colors: [topColor, colors.base]),
                            startPoint: CGPoint(x: 0, y: h * 0.45),
                            endPoint: CGPoint(x: 0, y: h)
                        )
                    )
                }

                // Reflective lake strip
                let waterY = h * 0.67
                let waterRect = CGRect(x: 0, y: waterY, width: w, height: h - waterY)
                ctx.fill(
                    Path(waterRect),
                    with: .linearGradient(
                        Gradient(colors: [mix(colors.horizon, .white, t: 0.25).opacity(0.65), colors.middle.opacity(0.75), colors.base]),
                        startPoint: CGPoint(x: 0, y: waterY),
                        endPoint: CGPoint(x: 0, y: h)
                    )
                )

                // Water shimmer lines
                for i in 0..<28 {
                    let ry = waterY + pseudoRandom(i * 29 + 4) * (h - waterY) * 0.72
                    let rx = orbCenter.x + (pseudoRandom(i * 19 + 9) - 0.5) * w * 0.34
                    let rw = 6 + pseudoRandom(i * 13 + 3) * 18
                    var line = Path()
                    line.move(to: CGPoint(x: rx, y: ry))
                    line.addLine(to: CGPoint(x: rx + rw, y: ry))
                    ctx.stroke(line, with: .color(colors.orb.opacity(0.28)), lineWidth: 1.0)
                }

                // Campus skyline silhouette (hidden during vacation snow/surf)
                if vacation == nil {
                    let floorY = h * 0.675
                    let unit = min(w / 96.0, h / 60.0)
                    var campus = Path()
                    var windows = Path()
                    for i in 0..<8 {
                        let bx = w * 0.14 + Double(i) * 4.2 * unit
                        let tall = i == 3 ? 8.5 : (3.0 + Double((i * 3 + 1) % 4))
                        campus.addRect(CGRect(x: bx, y: floorY - tall * unit, width: 3.8 * unit, height: tall * unit))
                        for row in 1..<Int(tall) {
                            for col in 0..<3 {
                                let wx = bx + (0.45 + Double(col) * 1.05) * unit
                                let wy = floorY - Double(row) * unit
                                windows.addRect(CGRect(x: wx, y: wy, width: unit * 0.45, height: unit * 0.5))
                            }
                        }
                    }
                    // Clock tower spire
                    let towerX = w * 0.14 + 3 * 4.2 * unit + 1.9 * unit
                    campus.move(to: CGPoint(x: towerX - 2.1 * unit, y: floorY - 8.5 * unit))
                    campus.addLine(to: CGPoint(x: towerX, y: floorY - 11.2 * unit))
                    campus.addLine(to: CGPoint(x: towerX + 2.1 * unit, y: floorY - 8.5 * unit))
                    campus.closeSubpath()

                    ctx.fill(campus, with: .color(mix(colors.middle, colors.base, t: 0.60).opacity(0.85)))
                    ctx.fill(windows, with: .color(Color(red: 1.0, green: 0.85, blue: 0.58).opacity(0.25 + 0.48 * starsAlpha)))
                }

                // Foreground shoreline + pine silhouettes
                var leftShore = Path()
                leftShore.move(to: CGPoint(x: 0, y: h * 0.64))
                leftShore.addQuadCurve(to: CGPoint(x: w * 0.44, y: h * 0.78), control: CGPoint(x: w * 0.24, y: h * 0.68))
                leftShore.addLine(to: CGPoint(x: 0, y: h))
                leftShore.closeSubpath()
                ctx.fill(leftShore, with: .color(mix(colors.base, colors.leaves, t: 0.26)))

                var rightShore = Path()
                rightShore.move(to: CGPoint(x: w, y: h * 0.63))
                rightShore.addQuadCurve(to: CGPoint(x: w * 0.64, y: h * 0.77), control: CGPoint(x: w * 0.82, y: h * 0.66))
                rightShore.addLine(to: CGPoint(x: w, y: h))
                rightShore.closeSubpath()
                ctx.fill(rightShore, with: .color(mix(colors.base, colors.leaves, t: 0.24)))

                // Cozy snowy winter cabin on right shore when winter & no mascot
                if snowEnabled && mascotAsset == nil {
                    let cx = w * 0.82
                    let cy = h * 0.71
                    let cw: CGFloat = 34
                    let ch: CGFloat = 22
                    let wall = CGRect(x: cx - cw / 2, y: cy - ch, width: cw, height: ch)
                    ctx.fill(Path(wall), with: .color(Color(red: 0.36, green: 0.23, blue: 0.18)))
                    var roof = Path()
                    roof.move(to: CGPoint(x: cx - cw * 0.65, y: cy - ch + 2))
                    roof.addLine(to: CGPoint(x: cx, y: cy - ch - 13))
                    roof.addLine(to: CGPoint(x: cx + cw * 0.65, y: cy - ch + 2))
                    roof.closeSubpath()
                    ctx.fill(roof, with: .color(Color(red: 0.90, green: 0.95, blue: 1.0)))
                    let win = CGRect(x: cx - 5, y: cy - ch + 7, width: 10, height: 9)
                    ctx.fill(Path(roundedRect: win, cornerRadius: 2), with: .color(Color(red: 1.0, green: 0.84, blue: 0.45)))
                }

                // Winter snowfall particles
                if snowEnabled {
                    for i in 0..<42 {
                        let px = pseudoRandom(i * 41 + 9) * w
                        let py = pseudoRandom(i * 53 + 17) * h * 0.82
                        let pr = 1.0 + pseudoRandom(i * 11 + 2) * 2.0
                        let alpha = 0.25 + pseudoRandom(i * 7 + 5) * 0.45
                        ctx.fill(Path(ellipseIn: CGRect(x: px - pr, y: py - pr, width: pr * 2, height: pr * 2)), with: .color(.white.opacity(alpha)))
                    }
                }
            }

            // 2. Festival / Vacation Mascot positioned on the right above upcoming courses
            if let mascotAsset {
                Image(mascotAsset)
                    .resizable()
                    .scaledToFit()
                    .frame(height: 112)
                    .shadow(color: .black.opacity(0.28), radius: 8, y: 4)
                    .padding(.trailing, mascotTrailingPadding)
                    .padding(.bottom, mascotBottomPadding)
                    .allowsHitTesting(false)
            }

            // 3. Soft edge scrims for guaranteed text readability (left greeting + bottom course preview)
            LinearGradient(
                colors: [colors.base.opacity(0.62), colors.base.opacity(0.26), .clear],
                startPoint: .leading,
                endPoint: .trailing
            )
            .allowsHitTesting(false)

            LinearGradient(
                colors: [.clear, .clear, colors.base.opacity(0.76)],
                startPoint: .top,
                endPoint: .bottom
            )
            .allowsHitTesting(false)
        }
    }

    private func pseudoRandom(_ seed: Int) -> Double {
        let x = sin(Double(seed) * 12.9898 + 78.233) * 43758.5453
        return x - floor(x)
    }

    private func mix(_ a: Color, _ b: Color, t: Double) -> Color {
        let clamped = max(0, min(1, t))
        let uiA = UIColor(a)
        let uiB = UIColor(b)
        var r1: CGFloat = 0, g1: CGFloat = 0, b1: CGFloat = 0, a1: CGFloat = 0
        var r2: CGFloat = 0, g2: CGFloat = 0, b2: CGFloat = 0, a2: CGFloat = 0
        uiA.getRed(&r1, green: &g1, blue: &b1, alpha: &a1)
        uiB.getRed(&r2, green: &g2, blue: &b2, alpha: &a2)
        return Color(
            red: Double(r1 + (r2 - r1) * clamped),
            green: Double(g1 + (g2 - g1) * clamped),
            blue: Double(b1 + (b2 - b1) * clamped),
            opacity: Double(a1 + (a2 - a1) * clamped)
        )
    }
}
