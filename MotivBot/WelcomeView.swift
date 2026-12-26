import SwiftUI

/// The first screen: what MotivBot is, what to expect, the language choice (the only place it can change)
/// and the consent to store the results, which Start needs.
struct WelcomeView: View {

    @Environment(WellBeingViewModel.self) var viewModel
    @Environment(LocalizationManager.self) var localization
    let onStart: () -> Void

    var body: some View {
        ScrollView {
            ScreenColumn(spacing: DSSpacing.xl) {
                header
                    .dsAppear()

                expectations
                    .dsAppear(delay: 0.1)

                languageSection
                    .dsAppear(delay: 0.2)

                consentSection
                    .dsAppear(delay: 0.3)
            }
            .padding(.top, DSSpacing.l)
            .padding(.bottom, DSSpacing.l)
        }
        .scrollBounceBehavior(.basedOnSize)
        .safeAreaInset(edge: .top) { TopBar() }
        .safeAreaInset(edge: .bottom) {
            BottomActionBar {
                // The consent card can be below the fold; say why Start is disabled.
                if isOverForToday || !viewModel.hasConsented {
                    Text(isOverForToday
                        ? localization.localizedString("welcome_daily_limit_reached", DailyLimit.analysesPerDay)
                        : localization.localizedString("consent_required_hint"))
                        .font(DSFont.caption)
                        .foregroundStyle(Color.dsTextSecondary)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                        .dsBodyText()
                }
                Button(action: onStart) {
                    DSButtonLabel(title: localization.localizedString("welcome_start"), systemImage: "arrow.forward")
                }
                .buttonStyle(.dsPrimary)
                .disabled(isOverForToday || !viewModel.hasConsented)
            }
            .dsAppear(delay: 0.4)
        }
    }

    private var isOverForToday: Bool { viewModel.analysesLeftToday == 0 }

    private var header: some View {
        VStack(alignment: .leading, spacing: DSSpacing.s) {
            Image(systemName: "leaf.fill")
                .font(.system(.largeTitle))
                .foregroundStyle(Color.dsBrand)
                .frame(width: 64, height: 64)
                .background(Color.dsBrandSoft, in: RoundedRectangle(cornerRadius: DSRadius.medium + 4, style: .continuous))
                .accessibilityHidden(true)

            Text(localization.localizedString("app_title"))
                .font(DSFont.display)
                .foregroundStyle(Color.dsTextPrimary)
                .dsTitleText()
                .accessibilityAddTraits(.isHeader)

            Text(localization.localizedString("welcome_tagline"))
                .font(DSFont.body)
                .foregroundStyle(Color.dsTextSecondary)
                .dsBodyText()
        }
    }

    private var expectations: some View {
        VStack(alignment: .leading, spacing: DSSpacing.m) {
            Text(localization.localizedString("welcome_expect_title"))
                .font(DSFont.heading)
                .foregroundStyle(Color.dsTextPrimary)
                .dsTitleText()
                .accessibilityAddTraits(.isHeader)

            expectationRow("clock", text: localization.localizedString("welcome_expect_time"))
            expectationRow("text.bubble", text: localization.localizedString("welcome_expect_steps"))
            expectationRow("calendar", text: localization.localizedString(
                "welcome_daily_allowance", DailyLimit.analysesPerDay, viewModel.analysesLeftToday
            ))

            Divider().overlay(Color.dsStroke)

            Label {
                Text(localization.localizedString("welcome_not_diagnosis"))
                    .font(DSFont.callout)
                    .foregroundStyle(Color.dsTextSecondary)
                    .dsBodyText()
            } icon: {
                Image(systemName: "info.circle")
                    .foregroundStyle(Color.dsTextSecondary)
            }
        }
        .dsCard()
    }

    private func expectationRow(_ systemImage: String, text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: DSSpacing.s) {
            Image(systemName: systemImage)
                .foregroundStyle(Color.dsBrand)
                .frame(width: 24)
                .accessibilityHidden(true)
            Text(text)
                .font(DSFont.body)
                .foregroundStyle(Color.dsTextPrimary)
                .dsBodyText()
        }
        .accessibilityElement(children: .combine)
    }

    private var consentSection: some View {
        VStack(alignment: .leading, spacing: DSSpacing.m) {
            Text(localization.localizedString("consent_title"))
                .font(DSFont.heading)
                .foregroundStyle(Color.dsTextPrimary)
                .dsTitleText()
                .accessibilityAddTraits(.isHeader)

            Text(localization.localizedString("consent_body"))
                .font(DSFont.callout)
                .foregroundStyle(Color.dsTextSecondary)
                .dsBodyText()

            Button {
                viewModel.setConsent(!viewModel.hasConsented)
            } label: {
                HStack(spacing: DSSpacing.s) {
                    Image(systemName: viewModel.hasConsented ? "checkmark.square.fill" : "square")
                        .font(.system(.title2))
                        .foregroundStyle(viewModel.hasConsented ? Color.dsBrand : Color.dsTextTertiary)
                        .accessibilityHidden(true)
                    Text(localization.localizedString("consent_agree"))
                        .font(DSFont.body)
                        .foregroundStyle(Color.dsTextPrimary)
                        .multilineTextAlignment(.leading)
                        .dsBodyText()
                    Spacer(minLength: 0)
                }
                .frame(minHeight: DSSize.minTap)
                .contentShape(Rectangle())
            }
            .buttonStyle(.dsPressable)
            .accessibilityIdentifier("consent")
            .accessibilityAddTraits(viewModel.hasConsented ? [.isToggle, .isSelected] : .isToggle)
            .sensoryFeedback(.selection, trigger: viewModel.hasConsented)
        }
        .dsCard()
    }

    private var languageSection: some View {
        VStack(alignment: .leading, spacing: DSSpacing.xs) {
            Text(localization.localizedString("welcome_language_label"))
                .font(DSFont.label)
                .foregroundStyle(Color.dsTextSecondary)
                .accessibilityAddTraits(.isHeader)
            LanguagePicker()
            Text(localization.localizedString("welcome_language_hint"))
                .font(DSFont.footnote)
                .foregroundStyle(Color.dsTextSecondary)
                .dsBodyText()
        }
    }
}

#if DEBUG
#Preview("Light") {
    PreviewHost { WelcomeView(onStart: {}) }
}

#Preview("Dark") {
    PreviewHost { WelcomeView(onStart: {}) }
        .preferredColorScheme(.dark)
}

#Preview("Persian (RTL)") {
    PreviewHost(language: .persian) { WelcomeView(onStart: {}) }
}
#endif
