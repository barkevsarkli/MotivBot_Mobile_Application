import SwiftUI

struct ResultView: View {

    @Environment(WellBeingViewModel.self) var viewModel
    @Environment(LocalizationManager.self) var localization
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @FocusState private var isCommentFocused: Bool
    @State private var exportFile: ResultExportFile?
    @State private var showExportOptions = false
    /// What the export sheet chose; shared once that sheet has closed, so two sheets never overlap.
    @State private var pendingExportFile: ResultExportFile?
    @State private var pendingCSVShare = false
    @State private var hasAppeared = false
    /// The swipe tip pops up once by itself; the info button next to the messages title shows it again.
    @State private var showSwipeTip = false

    var body: some View {
        @Bindable var viewModel = viewModel

        ScrollView {
            ScreenColumn(spacing: DSSpacing.l) {
                if viewModel.isCompleted {
                    completion
                        .transition(.opacity.combined(with: .scale(scale: reduceMotion ? 1 : 0.96)))
                } else {
                    results
                        .transition(.opacity)
                }
            }
            .padding(.top, DSSpacing.xs)
            .padding(.bottom, DSSpacing.xl)
        }
        .scrollDismissesKeyboard(.interactively)
        .safeAreaInset(edge: .top) {
            TopBar { EmptyView() } trailing: {
                if canExport {
                    GlassIconButton(
                        systemImage: "square.and.arrow.down",
                        accessibilityLabel: localization.localizedString("export_button")
                    ) {
                        showExportOptions = true
                    }
                    .transition(.opacity.combined(with: .scale(scale: reduceMotion ? 1 : 0.8)))
                }
            }
        }
        .animation(DSMotion.animation(DSMotion.soft, reduceMotion: reduceMotion), value: viewModel.isCompleted)
        .sensoryFeedback(.success, trigger: hasAppeared) { _, appeared in appeared }
        .onAppear { hasAppeared = true }
        .sheet(isPresented: $showExportOptions, onDismiss: presentPendingShare) {
            if let summary = viewModel.resultSummary {
                ExportOptionsSheet(
                    summary: summary,
                    localization: localization,
                    canShareCSV: viewModel.csvFileURL != nil,
                    onFile: { file in
                        pendingExportFile = file
                        showExportOptions = false
                    },
                    onShareCSV: {
                        pendingCSVShare = true
                        showExportOptions = false
                    }
                )
            }
        }
        .sheet(item: $exportFile) { file in
            ExportShareSheet(file: file)
                .presentationDetents([.medium, .large])
                .ignoresSafeArea()
        }
        .sheet(isPresented: $viewModel.showShareSheet) {
            if let csvURL = viewModel.csvFileURL {
                ShareSheet(activityItems: [csvURL])
            }
        }
    }

    /// The download button is only on the results, not on the thank-you screen after Submit.
    private var canExport: Bool {
        !viewModel.isCompleted && viewModel.resultSummary != nil
    }

    // MARK: - Results

    @ViewBuilder
    private var results: some View {
        header
            .dsAppear()

        if let prediction = viewModel.prediction {
            // First, so nobody has to swipe through the messages or export anything to see it.
            if viewModel.elevatedRisk {
                supportCard
                    .dsAppear(delay: 0.1)
            }

            // The levels are only in the PDF / image summary, not on this screen.
            if !prediction.messages.isEmpty {
                messages(prediction.messages)
                    .dsAppear(delay: 0.2)
                commentField
                    .dsAppear(delay: 0.275)
            }

            if prediction.backupReason != nil {
                infoNote("backup_messages_note")
                    .dsAppear(delay: 0.325)
            }

            infoNote("result_disclaimer")
                .dsAppear(delay: 0.35)
        }

        // Opens the post-test, which completes the session. Rating the messages and the comment stay optional.
        Button {
            isCommentFocused = false
            viewModel.continueToPostTest()
        } label: {
            DSButtonLabel(title: localization.localizedString("continue_to_post_test"), systemImage: "arrow.forward")
        }
        .buttonStyle(.dsPrimary)
        .dsAppear(delay: 0.45)
    }

    /// Points to people who can help when the answers suggest an elevated risk. The export shows the same text.
    private var supportCard: some View {
        VStack(alignment: .leading, spacing: DSSpacing.xs) {
            sectionTitle("support_title")
            Text(localization.localizedString("support_body"))
                .font(DSFont.body)
                .foregroundStyle(Color.dsTextPrimary)
                .dsBodyText()
        }
        .dsCard(fill: .dsCareSoft, stroke: .dsCare, padding: DSSpacing.m)
        .accessibilityElement(children: .combine)
    }

    /// An optional comment on the messages as a whole; uploaded when the participant continues.
    private var commentField: some View {
        let shape = RoundedRectangle(cornerRadius: DSRadius.medium, style: .continuous)
        let text = Binding(get: { viewModel.messageComment }, set: { viewModel.setMessageComment($0) })

        return VStack(alignment: .leading, spacing: DSSpacing.xs) {
            sectionTitle("message_comment_title")
            Text(localization.localizedString("message_comment_hint"))
                .font(DSFont.footnote)
                .foregroundStyle(Color.dsTextSecondary)
                .dsBodyText()
            TextField(localization.localizedString("message_comment_placeholder"), text: text, axis: .vertical)
                .focused($isCommentFocused)
                .lineLimit(4...10)
                .font(DSFont.body)
                .foregroundStyle(Color.dsTextPrimary)
                .padding(DSSpacing.m)
                .background(Color.dsSurface, in: shape)
                .overlay(shape.strokeBorder(isCommentFocused ? Color.dsBrand : Color.dsStroke, lineWidth: isCommentFocused ? 1.5 : 1))
                .animation(DSMotion.quick, value: isCommentFocused)
                .accessibilityLabel(localization.localizedString("message_comment_title"))
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: DSSpacing.xs) {
            Text(localization.localizedString("result_title"))
                .font(DSFont.display)
                .foregroundStyle(Color.dsTextPrimary)
                .dsTitleText()
                .accessibilityAddTraits(.isHeader)
            Text(localization.localizedString("result_subtitle"))
                .font(DSFont.body)
                .foregroundStyle(Color.dsTextSecondary)
                .dsBodyText()
        }
    }

    private func messages(_ messages: [PredictionResponse.Message]) -> some View {
        @Bindable var viewModel = viewModel
        // The deck shows the messages by category; a reaction is stored under the pipeline's index.
        let order = MessageCategoryStyle.orderedIndices(messages)

        return VStack(alignment: .leading, spacing: DSSpacing.s) {
            HStack(spacing: DSSpacing.xs) {
                sectionTitle("messages_title")
                Spacer(minLength: 0)
                swipeTipButton
            }
            MessageDeck(
                messages: order.map { messages[$0] },
                index: $viewModel.messageDeckIndex,
                strings: MessageDeck.Strings(
                    hint: localization.localizedString("messages_swipe_hint"),
                    like: localization.localizedString("message_like"),
                    dislike: localization.localizedString("message_dislike"),
                    doneTitle: localization.localizedString("messages_done_title"),
                    doneBody: localization.localizedString("messages_done_body"),
                    replay: localization.localizedString("messages_replay"),
                    categoryTitle: { localization.localizedString($0.titleKey) }
                )
            ) { position, reaction in
                viewModel.reactToMessage(order[position], reaction)
            }
        }
        .task { await showSwipeTipOnce() }
    }

    private var swipeTipButton: some View {
        Button {
            showSwipeTip = true
        } label: {
            Image(systemName: "info.circle")
                .font(.system(.body, weight: .semibold))
                .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                .foregroundStyle(Color.dsBrand)
                .frame(width: DSSize.minTap, height: DSSize.minTap)
                .contentShape(Rectangle())
        }
        .buttonStyle(.dsPressable)
        .accessibilityLabel(localization.localizedString("messages_swipe_info"))
        .popover(isPresented: $showSwipeTip, arrowEdge: .top) {
            SwipeTip(text: localization.localizedString("messages_swipe_hint"))
                .presentationCompactAdaptation(.popover)
        }
    }

    /// Pops the swipe tip up shortly after the cards appear, and closes it again after a few seconds.
    private func showSwipeTipOnce() async {
        guard !viewModel.hasShownSwipeTip else { return }
        guard (try? await Task.sleep(for: .seconds(1.2))) != nil else { return }
        viewModel.hasShownSwipeTip = true
        showSwipeTip = true
        guard (try? await Task.sleep(for: .seconds(5))) != nil else { return }
        showSwipeTip = false
    }

    private func infoNote(_ key: String) -> some View {
        Label {
            Text(localization.localizedString(key))
                .font(DSFont.footnote)
                .foregroundStyle(Color.dsTextSecondary)
                .dsBodyText()
        } icon: {
            Image(systemName: "info.circle")
                .foregroundStyle(Color.dsTextSecondary)
        }
        .padding(.horizontal, DSSpacing.xxs)
    }

    // MARK: - Export

    private func presentPendingShare() {
        if let file = pendingExportFile {
            pendingExportFile = nil
            exportFile = file
        } else if pendingCSVShare {
            pendingCSVShare = false
            viewModel.showShareSheet = true
        }
    }

    // MARK: - Completion

    private var completion: some View {
        VStack(spacing: DSSpacing.l) {
            Spacer(minLength: DSSpacing.xxl)

            Image(systemName: "leaf.fill")
                .font(.system(size: 40))
                .foregroundStyle(Color.dsSteady)
                .frame(width: 96, height: 96)
                .background(Color.dsSteadySoft, in: Circle())
                .symbolEffect(.bounce, options: .nonRepeating, value: viewModel.isCompleted)
                .accessibilityHidden(true)

            VStack(spacing: DSSpacing.s) {
                Text(localization.localizedString("completion_title"))
                    .font(DSFont.display)
                    .foregroundStyle(Color.dsTextPrimary)
                    .dsTitleText()
                    .multilineTextAlignment(.center)
                    .accessibilityAddTraits(.isHeader)
                Text(localization.localizedString("completion_message"))
                    .font(DSFont.body)
                    .foregroundStyle(Color.dsTextSecondary)
                    .multilineTextAlignment(.center)
                    .dsBodyText()
            }

            Button {
                ResultExporter.removeFiles()
                viewModel.restartAssessment()
            } label: {
                DSButtonLabel(title: localization.localizedString("restart_button"), systemImage: "arrow.counterclockwise")
            }
            .buttonStyle(.dsSecondary)
        }
        .frame(maxWidth: .infinity)
    }

    private func sectionTitle(_ key: String) -> some View {
        Text(localization.localizedString(key))
            .font(DSFont.heading)
            .foregroundStyle(Color.dsTextPrimary)
            .dsTitleText()
            .accessibilityAddTraits(.isHeader)
    }
}

#if DEBUG
#Preview("Light") {
    PreviewHost(.result(elevatedRisk: true)) { ResultView() }
}

#Preview("Dark") {
    PreviewHost(.result(elevatedRisk: false)) { ResultView() }
        .preferredColorScheme(.dark)
}

#Preview("Persian (RTL)") {
    PreviewHost(.result(elevatedRisk: true), language: .persian) { ResultView() }
}

#Preview("Completed") {
    PreviewHost(.completed) { ResultView() }
}
#endif
