import SwiftUI

// The scales of the pre-test and post-test. Port of DSSam.kt and DSRatingScale.kt in the Android app: the
// figures must look the same on both, since they are part of the instrument.

// MARK: - Manikin

/// One figure of the Self-Assessment Manikin (Bradley & Lang 1994), drawn on a 100 x 116 grid. `value` is
/// 1, 3, 5, 7 or 9. Each scale changes one thing only, as on the paper test:
/// - valence: the face, from a frown to a broad smile;
/// - arousal: the burst in the belly, from a dot with sleepy eyes to an explosion;
/// - dominance: the size of the figure, from tiny to filling its frame.
struct SAMManikin: View {
    static let grid = CGSize(width: 100, height: 116)

    let dimension: SAMDimension
    let value: Int
    let line: Color
    let fill: Color

    private static let body: [CGPoint] = {
        let left: [(CGFloat, CGFloat)] = [
            (44, 40), (44, 46), // neck to shoulder
            (14, 46), (14, 70), (23, 70), (23, 58), // arm and hand
            (32, 58), (32, 82), // waist
            (25, 82), (25, 104), // hip and leg
            (15, 104), (15, 113), (46, 113), // foot
            (46, 96), // inner leg
        ]
        return (left + left.reversed().map { (100 - $0.0, $0.1) }).map { CGPoint(x: $0.0, y: $0.1) }
    }()
    private static let dominanceSizes: [CGFloat] = [0.36, 0.52, 0.68, 0.84, 1]
    private static let valenceMouths: [CGFloat] = [-1, -0.55, 0, 0.55, 1]

    private var level: Int { min(max((value - 1) / 2, 0), 4) }

    var body: some View {
        Canvas { context, size in
            Drawing(context: context, size: size, dimension: dimension, level: level, line: line, fill: fill).draw()
        }
        .accessibilityHidden(true)
    }

    private struct Drawing {
        let context: GraphicsContext
        let dimension: SAMDimension
        let level: Int
        let line: Color
        let fill: Color
        let unit: CGFloat
        let origin: CGPoint
        let stroke: StrokeStyle

        init(context: GraphicsContext, size: CGSize, dimension: SAMDimension, level: Int, line: Color, fill: Color) {
            let figureSize = dimension == .dominance ? SAMManikin.dominanceSizes[level] : 1
            self.context = context
            self.dimension = dimension
            self.level = level
            self.line = line
            self.fill = fill
            unit = min(size.width / grid.width, size.height / grid.height) * figureSize
            origin = CGPoint(x: size.width / 2 - grid.width / 2 * unit, y: size.height / 2 - grid.height / 2 * unit)
            // Lines get thinner with the figure on the dominance scale, as on the paper test.
            stroke = StrokeStyle(lineWidth: 1.6 * (dimension == .dominance ? 0.55 + 0.45 * figureSize : 1), lineCap: .round, lineJoin: .round)
        }

        func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: origin.x + x * unit, y: origin.y + y * unit) }

        func shape(_ path: Path) {
            context.fill(path, with: .color(fill))
            context.stroke(path, with: .color(line), style: stroke)
        }

        func segment(_ x1: CGFloat, _ y1: CGFloat, _ x2: CGFloat, _ y2: CGFloat) {
            context.stroke(Path { $0.move(to: p(x1, y1)); $0.addLine(to: p(x2, y2)) }, with: .color(line), style: stroke)
        }

        func circle(_ x: CGFloat, _ y: CGFloat, radius: CGFloat) -> Path {
            let center = p(x, y)
            return Path(ellipseIn: CGRect(x: center.x - radius * unit, y: center.y - radius * unit, width: 2 * radius * unit, height: 2 * radius * unit))
        }

        func roundedRect(_ x1: CGFloat, _ y1: CGFloat, _ x2: CGFloat, _ y2: CGFloat, radius: CGFloat) -> Path {
            let start = p(x1, y1)
            return Path(roundedRect: CGRect(x: start.x, y: start.y, width: (x2 - x1) * unit, height: (y2 - y1) * unit), cornerRadius: radius * unit)
        }

        func draw() {
            if dimension == .arousal { motionLines() }
            shape(Path { path in
                path.addLines(SAMManikin.body.map { p($0.x, $0.y) })
                path.closeSubpath()
            })
            if dimension == .arousal { burst() }
            // Head: the hair frames the face, which comes down below it to the neck.
            shape(roundedRect(30, 2, 70, 36, radius: 4))
            shape(roundedRect(35, 10, 65, 42, radius: 3))
            eyes()
            mouth()
        }

        /// Arousal: closed (sleepy) at 1, wide open at 9. Elsewhere plain dots.
        func eyes() {
            if dimension == .arousal && level == 0 {
                segment(40.5, 22, 46, 22)
                segment(54, 22, 59.5, 22)
            } else {
                let radius: CGFloat = dimension == .arousal && level == 4 ? 2.1 * 1.4 : 2.1
                context.fill(circle(43.5, 22, radius: radius), with: .color(line))
                context.fill(circle(56.5, 22, radius: radius), with: .color(line))
            }
        }

        func mouth() {
            switch dimension {
            case .valence:
                let curve = SAMManikin.valenceMouths[level]
                // Sad brows, inner ends raised, on the two unhappy faces.
                if curve < 0 {
                    let lift: CGFloat = level == 0 ? 3.2 : 2
                    segment(39.5, 17.5, 46, 17.5 - lift)
                    segment(60.5, 17.5, 54, 17.5 - lift)
                }
                let y: CGFloat = curve < 0 ? 35 : 31
                var path = Path()
                path.move(to: p(42, y))
                path.addQuadCurve(to: p(58, y), control: p(50, y + 9 * curve))
                if level == 4 {
                    // A broad, open smile.
                    path.closeSubpath()
                    context.fill(path, with: .color(line))
                } else {
                    context.stroke(path, with: .color(line), style: stroke)
                }
            case .arousal:
                if level == 4 {
                    context.stroke(circle(50, 33.5, radius: 2.8), with: .color(line), style: stroke)
                } else {
                    segment(45, 33.5, 55, 33.5)
                }
            case .dominance:
                segment(44.5, 33.5, 55.5, 33.5)
            }
        }

        /// A dot when calm, growing into an explosion that breaks out of the body.
        func burst() {
            guard level > 0 else {
                context.fill(circle(50, 72, radius: 2), with: .color(line))
                return
            }
            let (points, outer, inner): (Int, CGFloat, CGFloat) = [(6, 6.5, 3), (8, 11, 5), (9, 17, 7.5), (11, 30, 11)][level - 1]
            // Uneven spikes, so it reads as a burst rather than a star.
            let jitter: [CGFloat] = [1, 0.78, 0.94, 0.7, 1, 0.84, 0.9, 0.74, 0.98, 0.8, 0.92]
            shape(Path { path in
                path.addLines((0..<points * 2).map { index in
                    let angle = -CGFloat.pi / 2 + CGFloat(index) * .pi / CGFloat(points)
                    let radius = index.isMultiple(of: 2) ? outer * jitter[(index / 2) % jitter.count] : inner
                    return p(50 + cos(angle) * radius, 72 + sin(angle) * radius)
                })
                path.closeSubpath()
            })
        }

        /// Short strokes around the figure at 7 and 9, as if it were shaking.
        func motionLines() {
            guard level >= 3 else { return }
            var marks: [(CGFloat, CGFloat, CGFloat, CGFloat)] = [(6, 36, 10, 41), (5, 78, 10, 81)]
            if level == 4 { marks += [(21, 4, 25, 9), (3, 58, 8, 58), (7, 96, 11, 100)] }
            for (x1, y1, x2, y2) in marks {
                segment(x1, y1, x2, y2)
                segment(100 - x1, y1, 100 - x2, y2)
            }
        }
    }
}

// MARK: - SAM scale

/// The five figures above a nine-point rail, as in the paper test. Tapping a figure picks its point; tapping or
/// dragging along the rail picks any point. The scale runs from the leading edge, so 1 is on the right in Persian.
struct SAMScale: View {
    let dimension: SAMDimension
    let value: Int?
    let numberText: (Int) -> String
    let pointLabel: (Int) -> String
    /// What VoiceOver says for the rail before a point is chosen.
    let noSelection: String
    let onSelect: (Int) -> Void
    /// Follows a finished choice: a tap or the end of a drag, not VoiceOver's adjustments.
    let onSettle: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            // Five equal slots, so their centres sit above 1, 3, 5, 7 and 9 on the rail.
            HStack(spacing: 0) {
                ForEach(SAMDimension.figureValues, id: \.self, content: figure)
            }
            SAMRail(value: value, numberText: numberText, pointLabel: pointLabel, noSelection: noSelection, onSelect: onSelect, onSettle: onSettle)
        }
        .animation(DSMotion.quick, value: value)
        .sensoryFeedback(.selection, trigger: value)
    }

    private func figure(_ point: Int) -> some View {
        let isSelected = value == point
        // An even point lies between two figures; both are marked lightly.
        let isNeighbour = value.map { $0.isMultiple(of: 2) && abs($0 - point) == 1 } ?? false
        let shape = RoundedRectangle(cornerRadius: DSRadius.small, style: .continuous)
        return Button {
            onSelect(point)
            onSettle()
        } label: {
            SAMManikin(dimension: dimension, value: point, line: isSelected ? .dsBrand : .dsTextPrimary, fill: .dsSurface)
                .padding(3)
                .aspectRatio(SAMManikin.grid.width / SAMManikin.grid.height, contentMode: .fit)
                .background(isSelected ? Color.dsBrandSoft : Color.dsSurfaceMuted, in: shape)
                .overlay(shape.strokeBorder(
                    isSelected ? Color.dsBrand : isNeighbour ? Color.dsBrand.opacity(0.45) : Color.dsStroke,
                    lineWidth: isSelected ? 2 : 1
                ))
                .contentShape(shape)
        }
        .buttonStyle(.dsPressable)
        .padding(.horizontal, 3)
        .frame(maxWidth: .infinity)
        .accessibilityLabel(pointLabel(point))
        .accessibilityIdentifier("sam_\(point)")
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

/// Nine points, 1 to 9; point n sits at n/10 of the width.
private struct SAMRail: View {
    let value: Int?
    let numberText: (Int) -> String
    let pointLabel: (Int) -> String
    let noSelection: String
    let onSelect: (Int) -> Void
    let onSettle: () -> Void

    @Environment(\.layoutDirection) private var layoutDirection
    /// Locks a drag to horizontal or vertical on its first movement, so the page still scrolls over the rail.
    @State private var isHorizontalDrag: Bool?

    var body: some View {
        GeometryReader { geometry in
            let width = geometry.size.width
            ZStack {
                Capsule()
                    .fill(Color.dsStroke)
                    .frame(width: width * 0.8, height: 2)
                    .position(x: width / 2, y: 22)
                ForEach(SAMDimension.scale, id: \.self) { point in
                    let size: CGFloat = point.isMultiple(of: 2) ? 7 : 11
                    Circle()
                        .fill(Color.dsSurface)
                        .overlay(Circle().stroke(Color.dsTextTertiary, lineWidth: 1.5))
                        .frame(width: size, height: size)
                        .position(x: x(of: point, in: width), y: 22)
                    Text(numberText(point))
                        .font(.system(.caption, weight: point == value ? .bold : .regular))
                        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                        .foregroundStyle(point == value ? Color.dsBrand : Color.dsTextSecondary)
                        .position(x: x(of: point, in: width), y: 54)
                }
                if let value {
                    ZStack {
                        Circle().fill(Color.dsBrand.opacity(0.18)).frame(width: 32, height: 32)
                        Circle().fill(Color.dsBrand).frame(width: 18, height: 18)
                    }
                    .position(x: x(of: value, in: width), y: 22)
                }
            }
            .contentShape(Rectangle())
            .gesture(SpatialTapGesture().onEnded { tap in
                onSelect(point(at: tap.location.x, in: width))
                onSettle()
            })
            .simultaneousGesture(drag(width: width))
        }
        .frame(height: 66)
        // Positions here are physical and mirrored by hand, so touches and drawing always agree.
        .environment(\.layoutDirection, .leftToRight)
        .accessibilityElement()
        .accessibilityValue(value.map(pointLabel) ?? noSelection)
        .accessibilityAdjustableAction { direction in
            let current = value ?? 5
            switch direction {
            case .increment: onSelect(min(current + 1, SAMDimension.scale.upperBound))
            case .decrement: onSelect(max(current - 1, SAMDimension.scale.lowerBound))
            @unknown default: break
            }
        }
    }

    private func drag(width: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 8)
            .onChanged { drag in
                if isHorizontalDrag == nil {
                    isHorizontalDrag = abs(drag.translation.width) > abs(drag.translation.height)
                }
                guard isHorizontalDrag == true else { return }
                onSelect(point(at: drag.location.x, in: width))
            }
            .onEnded { _ in
                if isHorizontalDrag == true { onSettle() }
                isHorizontalDrag = nil
            }
    }

    private func x(of point: Int, in width: CGFloat) -> CGFloat {
        let fromStart = CGFloat(point) / 10 * width
        return layoutDirection == .rightToLeft ? width - fromStart : fromStart
    }

    private func point(at x: CGFloat, in width: CGFloat) -> Int {
        let fromStart = layoutDirection == .rightToLeft ? width - x : x
        let point = Int((fromStart / max(width, 1) * 10).rounded())
        return min(max(point, SAMDimension.scale.lowerBound), SAMDimension.scale.upperBound)
    }
}

// MARK: - Rating scale

/// A row of numbered points, e.g. 1 to 7 for agreement. It runs from the leading edge, so 1 is on the right in Persian.
struct RatingScale: View {
    let points: ClosedRange<Int>
    let value: Int?
    let numberText: (Int) -> String
    /// What VoiceOver says for a point, e.g. "4 · Neither agree nor disagree".
    let pointLabel: (Int) -> String
    let onSelect: (Int) -> Void

    var body: some View {
        HStack(spacing: 6) {
            ForEach(points, id: \.self) { point in
                let isSelected = point == value
                let shape = RoundedRectangle(cornerRadius: DSRadius.small, style: .continuous)
                Button {
                    onSelect(point)
                } label: {
                    Text(numberText(point))
                        .font(DSFont.heading)
                        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                        .foregroundStyle(isSelected ? Color.dsOnBrand : Color.dsTextPrimary)
                        .frame(maxWidth: .infinity, minHeight: DSSize.answerOptionMinHeight)
                        .background(isSelected ? Color.dsBrand : Color.dsSurfaceMuted, in: shape)
                        .overlay(shape.strokeBorder(isSelected ? Color.dsBrand : Color.dsStroke, lineWidth: isSelected ? 2 : 1))
                        .contentShape(shape)
                }
                .buttonStyle(.dsPressable)
                .accessibilityLabel(pointLabel(point))
                .accessibilityIdentifier("sse_\(point)")
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
        .animation(DSMotion.quick, value: value)
        .sensoryFeedback(.selection, trigger: value)
    }
}

/// The labels of the first, (optional) middle and last point under a scale.
struct ScaleLabels: View {
    let start: String
    var middle: String? = nil
    let end: String

    var body: some View {
        HStack(alignment: .top, spacing: DSSpacing.xs) {
            Text(start)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let middle {
                Text(middle)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
            }
            Text(end)
                .multilineTextAlignment(.trailing)
                .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .font(DSFont.caption)
        .foregroundStyle(Color.dsTextSecondary)
        .accessibilityHidden(true)
    }
}
