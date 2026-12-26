import SwiftUI

/// The pre-test or post-test, one question per page: the three SAM scales, then the six state self-esteem items.
/// `.pre` comes after the welcome screen, before the emotion text; `.post` after the messages, and it completes
/// the session. An answer moves on by itself after a short pause; the last page waits for the button.
struct StateTestView: View {

    let phase: TestPhase
    let sam: SAMAnswers
    let selfEsteem: SelfEsteemAnswers
    /// Whether Back on the first page leaves the test (`onExit`).
    let canExit: Bool
    let onRateSAM: (SAMDimension, Int) -> Void
    let onRateSelfEsteem: (SelfEsteemItem, Int) -> Void
    let onExit: () -> Void
    let onFinish: () -> Void

    @Environment(LocalizationManager.self) private var localization
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var index: Int
    @State private var isNavigatingBack = false
    /// The pending move to the next page; cancelled when the participant acts first.
    @State private var advanceTask: Task<Void, Never>?

    private let steps = StateTestStep.all

    init(
        phase: TestPhase,
        sam: SAMAnswers,
        selfEsteem: SelfEsteemAnswers,
        canExit: Bool,
        onRateSAM: @escaping (SAMDimension, Int) -> Void,
        onRateSelfEsteem: @escaping (SelfEsteemItem, Int) -> Void,
        onExit: @escaping () -> Void,
        onFinish: @escaping () -> Void
    ) {
        self.phase = phase
        self.sam = sam
        self.selfEsteem = selfEsteem
        self.canExit = canExit
        self.onRateSAM = onRateSAM
        self.onRateSelfEsteem = onRateSelfEsteem
        self.onExit = onExit
        self.onFinish = onFinish
        // Opens on the first unanswered page; coming back from the emotion text opens the last one.
        let all = StateTestStep.all
        _index = State(initialValue: all.firstIndex { Self.answer(to: $0, sam, selfEsteem) == nil } ?? all.count - 1)
    }

    var body: some View {
        ScrollView {
            ScreenColumn(spacing: DSSpacing.l) {
                intro
                    .dsAppear()
                card
                    .id(index)
                    .transition(pageTransition)
            }
            .padding(.top, DSSpacing.xs)
            .padding(.bottom, DSSpacing.l)
        }
        .safeAreaInset(edge: .top) { header }
        .safeAreaInset(edge: .bottom) { actionBar }
        .onDisappear { advanceTask?.cancel() }
    }

    // MARK: - Parts

    private var header: some View {
        let answered = steps.map { answer(to: $0) != nil }
        return VStack(spacing: 0) {
            TopBar {
                if canGoBack {
                    GlassIconButton(systemImage: "chevron.backward", accessibilityLabel: localization.localizedString("back_button"), action: goBack)
                        .transition(.opacity)
                }
            }
            ScreenColumn(spacing: DSSpacing.xs) {
                Text(localization.localizedString("question_progress", localization.number(index + 1), localization.number(steps.count)))
                    .font(DSFont.label)
                    .foregroundStyle(Color.dsBrand)
                SegmentedProgressBar(
                    weights: steps.map { _ in 1 },
                    fractions: answered.map { $0 ? 1 : 0 },
                    accessibilityLabel: localization.localizedString("progress_label"),
                    accessibilityValue: localization.localizedString(
                        "overall_progress_value",
                        localization.number(answered.filter { $0 }.count),
                        localization.number(steps.count)
                    )
                )
            }
            .padding(.bottom, DSSpacing.s)
        }
    }

    private var actionBar: some View {
        let finishesSession = isLast && phase == .post
        return BottomActionBar {
            Button(action: advance) {
                DSButtonLabel(
                    title: localization.localizedString(finishesSession ? "complete_session" : "next_button"),
                    systemImage: finishesSession ? "checkmark" : "arrow.forward"
                )
            }
            .buttonStyle(.dsPrimary)
            .disabled(answer(to: steps[index]) == nil)
            .accessibilityIdentifier("state_test_next")
        }
    }

    /// The title on every page. The instructions only on the first page of each part, which are answered differently.
    private var intro: some View {
        let bodyKey: String? = index == 0
            ? "sam_\(phase.rawValue)_body"
            : index == steps.firstIndex(where: \.isSelfEsteem) ? "sse_body" : nil
        return VStack(alignment: .leading, spacing: DSSpacing.xs) {
            Text(localization.localizedString("sam_\(phase.rawValue)_title"))
                .font(bodyKey != nil ? DSFont.display : DSFont.label)
                .foregroundStyle(bodyKey != nil ? Color.dsTextPrimary : Color.dsTextSecondary)
                .dsTitleText()
                .accessibilityAddTraits(.isHeader)
            if let bodyKey {
                Text(localization.localizedString(bodyKey))
                    .font(DSFont.body)
                    .foregroundStyle(Color.dsTextSecondary)
                    .dsBodyText()
                    .transition(.opacity)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private var card: some View {
        let page = index
        switch steps[page] {
        case .sam(let dimension): samCard(dimension, page: page)
        case .selfEsteem(let item): selfEsteemCard(item, page: page)
        }
    }

    private func samCard(_ dimension: SAMDimension, page: Int) -> some View {
        let anchor = { (point: Int) in localization.localizedString(dimension.anchorKey(point) ?? "") }
        // An even point is named after the two figures it lies between.
        let label = { (point: Int) in
            pointText(point, point.isMultiple(of: 2)
                ? localization.localizedString("sam_between", anchor(point - 1), anchor(point + 1))
                : anchor(point))
        }
        return VStack(alignment: .leading, spacing: DSSpacing.m) {
            question(titleKey: dimension.titleKey, textKey: dimension.questionKey)
            VStack(spacing: DSSpacing.xs) {
                SAMScale(
                    dimension: dimension,
                    value: sam[dimension],
                    numberText: localization.number,
                    pointLabel: label,
                    noSelection: localization.localizedString("sam_no_selection"),
                    onSelect: { onRateSAM(dimension, $0) },
                    onSettle: { answered(page) }
                )
                ScaleLabels(start: anchor(1), end: anchor(9))
            }
            selection(sam[dimension].map(label), hintKey: "sam_hint")
        }
        .dsCard(padding: DSSpacing.m)
    }

    private func selfEsteemCard(_ item: SelfEsteemItem, page: Int) -> some View {
        let anchor = { (point: Int) in localization.localizedString(SelfEsteemItem.anchorKey(point) ?? "") }
        // Only 1, 4 and 7 have a label on the form; the points in between are named after their neighbours.
        let label = { (point: Int) in
            if SelfEsteemItem.anchorValues.contains(point) { return pointText(point, anchor(point)) }
            let below = point < 4 ? 1 : 4
            return pointText(point, localization.localizedString("sam_between", anchor(below), anchor(below + 3)))
        }
        return VStack(alignment: .leading, spacing: DSSpacing.m) {
            question(titleKey: "sse_title", textKey: item.textKey)
            VStack(spacing: DSSpacing.xs) {
                RatingScale(
                    points: SelfEsteemItem.scale,
                    value: selfEsteem[item],
                    numberText: localization.number,
                    pointLabel: label
                ) { value in
                    onRateSelfEsteem(item, value)
                    answered(page)
                }
                ScaleLabels(start: anchor(1), middle: anchor(4), end: anchor(7))
            }
            selection(selfEsteem[item].map(label), hintKey: "sse_hint")
        }
        .dsCard(padding: DSSpacing.m)
    }

    private func pointText(_ point: Int, _ label: String) -> String { "\(localization.number(point)) · \(label)" }

    private func question(titleKey: String, textKey: String) -> some View {
        VStack(alignment: .leading, spacing: DSSpacing.xxs) {
            Text(localization.localizedString(titleKey))
                .font(DSFont.label)
                .foregroundStyle(Color.dsBrand)
            Text(localization.localizedString(textKey))
                .font(DSFont.title)
                .foregroundStyle(Color.dsTextPrimary)
                .dsBodyText()
                .accessibilityAddTraits(.isHeader)
        }
    }

    /// The choice in words under the scale, or a hint before anything is chosen.
    private func selection(_ choice: String?, hintKey: String) -> some View {
        Text(choice ?? localization.localizedString(hintKey))
            .font(choice == nil ? DSFont.footnote : DSFont.heading)
            .foregroundStyle(choice == nil ? Color.dsTextSecondary : Color.dsBrand)
            .dsBodyText()
            .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: - Navigation

    private var isLast: Bool { index == steps.count - 1 }
    private var canGoBack: Bool { index > 0 || canExit }

    private static func answer(to step: StateTestStep, _ sam: SAMAnswers, _ selfEsteem: SelfEsteemAnswers) -> Int? {
        switch step {
        case .sam(let dimension): return sam[dimension]
        case .selfEsteem(let item): return selfEsteem[item]
        }
    }

    private func answer(to step: StateTestStep) -> Int? { Self.answer(to: step, sam, selfEsteem) }

    private func goBack() {
        advanceTask?.cancel()
        if index > 0 {
            move(to: index - 1)
        } else if canExit {
            onExit()
        }
    }

    private func advance() {
        advanceTask?.cancel()
        guard answer(to: steps[index]) != nil else { return }
        if isLast {
            onFinish()
        } else {
            move(to: index + 1)
        }
    }

    /// Moves on after a short pause once an answer on `page` is made, unless it is the last page.
    private func answered(_ page: Int) {
        advanceTask?.cancel()
        guard page == index, !isLast else { return }
        advanceTask = Task {
            try? await Task.sleep(for: DSMotion.autoAdvanceDelay)
            guard !Task.isCancelled, index == page else { return }
            move(to: page + 1)
        }
    }

    private func move(to page: Int) {
        isNavigatingBack = page < index
        withAnimation(DSMotion.animation(DSMotion.standard, reduceMotion: reduceMotion)) { index = page }
    }

    private var pageTransition: AnyTransition {
        if reduceMotion { return .opacity }
        return .asymmetric(
            insertion: .move(edge: isNavigatingBack ? .leading : .trailing).combined(with: .opacity),
            removal: .move(edge: isNavigatingBack ? .trailing : .leading).combined(with: .opacity)
        )
    }
}

#if DEBUG
#Preview("SAM") {
    PreviewHost {
        StateTestView(phase: .pre, sam: SAMAnswers(), selfEsteem: SelfEsteemAnswers(), canExit: true,
                      onRateSAM: { _, _ in }, onRateSelfEsteem: { _, _ in }, onExit: {}, onFinish: {})
    }
}

#Preview("Self-esteem, Persian (RTL)") {
    PreviewHost(language: .persian) {
        StateTestView(phase: .post, sam: SAMAnswers(valence: 4, arousal: 6, dominance: 3), selfEsteem: SelfEsteemAnswers(), canExit: true,
                      onRateSAM: { _, _ in }, onRateSelfEsteem: { _, _ in }, onExit: {}, onFinish: {})
    }
}
#endif
