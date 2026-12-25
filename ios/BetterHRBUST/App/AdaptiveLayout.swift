import SwiftUI

// MARK: - iPhone Duo Reserved Regions & Fold Geometry (iOS 27.1+ with iOS 26.0 Fallback)

enum AdaptiveDivisionState: Equatable {
    case none
    /// Vertical hinge/fold line (height > width, e.g. book pose splitting leading/trailing)
    case vertical(CGRect)
    /// Horizontal hinge/fold line (width >= height, e.g. tabletop/laptop pose splitting top/bottom)
    case horizontal(CGRect)
}

struct ReservedRegionMetrics: Equatable {
    var topOcclusionInset: CGFloat = 0
    var bottomOcclusionInset: CGFloat = 0
    var leadingOcclusionInset: CGFloat = 0
    var trailingOcclusionInset: CGFloat = 0
    var division: AdaptiveDivisionState = .none

    var hasActiveDivision: Bool {
        division != .none
    }
}

extension GeometryProxy {
    /// Reads active hardware reserved regions (camera occlusions and hinge divisions)
    /// on iOS 27.1+ devices such as iPhone Duo, gracefully returning empty insets on iOS 26.
    func adaptiveReservedMetrics() -> ReservedRegionMetrics {
        if #available(iOS 27.1, *) {
            var metrics = ReservedRegionMetrics()
            let containerSize = size
            guard containerSize.width > 0, containerSize.height > 0 else { return metrics }

            let occlusions = reservedRegions(kind: .occlusion)
            for region in occlusions where region.isActive {
                let rect = region.frame
                if rect.maxY <= containerSize.height * 0.35 {
                    metrics.topOcclusionInset = max(metrics.topOcclusionInset, rect.maxY)
                } else if rect.minY >= containerSize.height * 0.65 {
                    metrics.bottomOcclusionInset = max(metrics.bottomOcclusionInset, containerSize.height - rect.minY)
                }
                if rect.maxX <= containerSize.width * 0.25 {
                    metrics.leadingOcclusionInset = max(metrics.leadingOcclusionInset, rect.maxX)
                } else if rect.minX >= containerSize.width * 0.75 {
                    metrics.trailingOcclusionInset = max(metrics.trailingOcclusionInset, containerSize.width - rect.minX)
                }
            }

            let divisions = reservedRegions(kind: .division)
            if let activeFold = divisions.first(where: { $0.isActive }) {
                let rect = activeFold.frame
                if rect.height > rect.width {
                    metrics.division = .vertical(rect)
                } else {
                    metrics.division = .horizontal(rect)
                }
            }
            return metrics
        } else {
            return ReservedRegionMetrics()
        }
    }
}

// MARK: - Adaptive Split Arrangement Container

/// Full-height adaptive two-pane container.
/// - On iOS 27.1+ when an iPhone Duo fold division is active (or `preferNativeArrangement` is true),
///   delegates to SwiftUI's `ArrangementView(.split)` so both panes align accurately along the physical crease.
/// - Otherwise arranges panes side-by-side on wide/regular canvases (with optional custom column width)
///   or stacks vertically on narrow canvases.
struct AdaptiveSplitArrangement<Primary: View, Secondary: View>: View {
    var spacing: CGFloat
    var preferSideBySide: Bool
    var preferNativeArrangement: Bool
    var hasActiveDivision: Bool
    var secondaryFixedWidth: CGFloat?
    var secondaryLeadingWhenSideBySide: Bool
    var primary: () -> Primary
    var secondary: () -> Secondary

    init(
        spacing: CGFloat = 16,
        preferSideBySide: Bool,
        preferNativeArrangement: Bool = false,
        hasActiveDivision: Bool = false,
        secondaryFixedWidth: CGFloat? = nil,
        secondaryLeadingWhenSideBySide: Bool = false,
        @ViewBuilder primary: @escaping () -> Primary,
        @ViewBuilder secondary: @escaping () -> Secondary
    ) {
        self.spacing = spacing
        self.preferSideBySide = preferSideBySide
        self.preferNativeArrangement = preferNativeArrangement
        self.hasActiveDivision = hasActiveDivision
        self.secondaryFixedWidth = secondaryFixedWidth
        self.secondaryLeadingWhenSideBySide = secondaryLeadingWhenSideBySide
        self.primary = primary
        self.secondary = secondary
    }

    var body: some View {
        if #available(iOS 27.1, *) {
            if hasActiveDivision || preferNativeArrangement {
                ArrangementView {
                    primary()
                } secondary: {
                    secondary()
                }
                .arrangementViewStyle(.split)
            } else {
                fallbackLayout
            }
        } else {
            fallbackLayout
        }
    }

    @ViewBuilder
    private var fallbackLayout: some View {
        if preferSideBySide {
            HStack(alignment: .top, spacing: spacing) {
                if secondaryLeadingWhenSideBySide {
                    secondaryPane
                    primaryPane
                } else {
                    primaryPane
                    secondaryPane
                }
            }
        } else {
            VStack(spacing: spacing) {
                primary()
                secondary()
            }
        }
    }

    @ViewBuilder
    private var primaryPane: some View {
        primary()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    @ViewBuilder
    private var secondaryPane: some View {
        if let secondaryFixedWidth {
            secondary()
                .frame(width: secondaryFixedWidth)
                .frame(maxHeight: .infinity)
        } else {
            secondary()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

// MARK: - Sheet Sizing & Layout Helpers

enum AdaptiveSheetStyle {
    case form
    case page
}

enum AdaptiveLayout {
    static func gridColumns(isRegular: Bool, minWidth: CGFloat = 320, spacing: CGFloat = 12) -> [GridItem] {
        if isRegular {
            return [GridItem(.adaptive(minimum: minWidth), spacing: spacing, alignment: .top)]
        }
        return [GridItem(.flexible(), spacing: spacing, alignment: .top)]
    }
}

private struct AdaptiveScrollBottomPaddingModifier: ViewModifier {
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.tabBarPlacement) private var tabBarPlacement
    var compact: CGFloat
    var regular: CGFloat

    private var hasBottomTabBar: Bool {
        if let placement = tabBarPlacement {
            return placement == .bottomBar
        }
        return horizontalSizeClass != .regular
    }

    func body(content: Content) -> some View {
        content.padding(.bottom, hasBottomTabBar ? compact : regular)
    }
}

private struct AdaptiveReadableWidthModifier: ViewModifier {
    var maxWidth: CGFloat

    func body(content: Content) -> some View {
        content
            .frame(maxWidth: maxWidth)
            .frame(maxWidth: .infinity)
    }
}

private struct AdaptiveListReadableMarginsModifier: ViewModifier {
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.tabBarPlacement) private var tabBarPlacement
    var maxWidth: CGFloat
    var compactBottom: CGFloat?
    var regularBottom: CGFloat?

    private var hasBottomTabBar: Bool {
        if let placement = tabBarPlacement {
            return placement == .bottomBar
        }
        return horizontalSizeClass != .regular
    }

    func body(content: Content) -> some View {
        GeometryReader { proxy in
            let horizontalMargin: CGFloat? = proxy.size.width > (maxWidth + 40)
                ? (proxy.size.width - maxWidth) / 2
                : nil
            let bottomMargin: CGFloat? = hasBottomTabBar ? compactBottom : regularBottom

            content
                .contentMargins(.horizontal, horizontalMargin, for: .scrollContent)
                .contentMargins(.bottom, bottomMargin, for: .scrollContent)
        }
    }
}

struct TabBarPlacementReporter: ViewModifier {
    @EnvironmentObject var app: AppState
    @Environment(\.tabBarPlacement) private var tabBarPlacement

    func body(content: Content) -> some View {
        content
            .onAppear {
                if app.tabBarPlacement != tabBarPlacement {
                    app.tabBarPlacement = tabBarPlacement
                }
            }
            .onChange(of: tabBarPlacement) { _, newValue in
                if app.tabBarPlacement != newValue {
                    app.tabBarPlacement = newValue
                }
            }
    }
}

private struct AdaptiveSheetSizingModifier: ViewModifier {
    var style: AdaptiveSheetStyle

    func body(content: Content) -> some View {
        switch style {
        case .form:
            content.presentationSizing(.form)
        case .page:
            content.presentationSizing(.page)
        }
    }
}

extension View {
    func adaptiveScrollBottomPadding(compact: CGFloat = 112, regular: CGFloat = 32) -> some View {
        modifier(AdaptiveScrollBottomPaddingModifier(compact: compact, regular: regular))
    }

    func adaptiveReadableWidth(_ maxWidth: CGFloat = 960) -> some View {
        modifier(AdaptiveReadableWidthModifier(maxWidth: maxWidth))
    }

    func adaptiveListReadableMargins(
        maxWidth: CGFloat = 820,
        compactBottom: CGFloat? = nil,
        regularBottom: CGFloat? = nil
    ) -> some View {
        modifier(AdaptiveListReadableMarginsModifier(
            maxWidth: maxWidth,
            compactBottom: compactBottom,
            regularBottom: regularBottom
        ))
    }

    func adaptiveSheetSizing(_ style: AdaptiveSheetStyle) -> some View {
        modifier(AdaptiveSheetSizingModifier(style: style))
    }
}
