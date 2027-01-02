import SwiftUI
import ShroviaCore

public struct FloatingDockNav: View {
    @Binding var selectedTab: AppTab

    public init(selectedTab: Binding<AppTab>) {
        self._selectedTab = selectedTab
    }

    public var body: some View {
        HStack(spacing: 4) {
            ForEach(AppTab.allCases) { tab in
                let isSelected = selectedTab == tab
                Button {
                    ShroviaHaptics.light()
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.78)) {
                        selectedTab = tab
                    }
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: isSelected ? tab.selectedSystemImage : tab.systemImage)
                            .font(.system(size: 18, weight: isSelected ? .semibold : .regular))
                        Text(tab.rawValue)
                            .font(.system(size: 11, weight: isSelected ? .bold : .semibold))
                    }
                    .foregroundStyle(isSelected ? ShroviaColors.accentPrimary : ShroviaColors.textPrimary.opacity(0.75))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                    .background {
                        if isSelected {
                            Capsule(style: .continuous)
                                .fill(
                                    LinearGradient(
                                        colors: [
                                            ShroviaColors.accentPrimary.opacity(0.32),
                                            ShroviaColors.accentPrimary.opacity(0.18),
                                        ],
                                        startPoint: .top,
                                        endPoint: .bottom
                                    )
                                )
                                .overlay(
                                    Capsule(style: .continuous)
                                        .strokeBorder(
                                            LinearGradient(
                                                colors: [
                                                    ShroviaColors.accentPrimary.opacity(0.80),
                                                    ShroviaColors.accentPrimary.opacity(0.35),
                                                ],
                                                startPoint: .top,
                                                endPoint: .bottom
                                            ),
                                            lineWidth: 1.25
                                        )
                                )
                        }
                    }
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .background(.ultraThinMaterial, in: Capsule(style: .continuous))
        .background(
            Capsule(style: .continuous)
                .fill(ShroviaColors.bgSurface.opacity(0.86))
        )
        .overlay(
            Capsule(style: .continuous)
                .strokeBorder(
                    LinearGradient(
                        colors: [
                            Color.white.opacity(0.42),
                            Color.white.opacity(0.14),
                            Color.white.opacity(0.05),
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    ),
                    lineWidth: 1.25
                )
        )
        .shadow(color: .black.opacity(0.50), radius: 20, y: 8)
    }
}

public struct MiniPlayerBar: View {
    let book: BookSummary
    let audio: AudioEngine
    let onTap: () -> Void

    public var body: some View {
        Button(action: onTap) {
            VStack(spacing: 0) {
                // Thin 2pt gradient progress line at the VERY TOP EDGE (matches Android NowPlayingBar)
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Rectangle()
                            .fill(ShroviaColors.borderSubtle)
                        Rectangle()
                            .fill(
                                LinearGradient(
                                    colors: [ShroviaColors.accentSecondary, ShroviaColors.accentPrimary],
                                    startPoint: .leading,
                                    endPoint: .trailing
                                )
                            )
                            .frame(width: geo.size.width * audio.progress)
                    }
                }
                .frame(height: 2.5)

                HStack(spacing: ShroviaSpacing.sm) {
                    Image(systemName: "chevron.up")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(ShroviaColors.textSecondary)

                    BookCoverView(book: book, size: 38, cornerRadius: ShroviaRadius.sm)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(
                            audio.currentChapter.map { "Chapter \($0.index + 1) · \($0.title)" }
                            ?? book.title
                        )
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(ShroviaColors.textPrimary)
                        .lineLimit(1)

                        Text(book.displayAuthor)
                            .font(.system(size: 11))
                            .foregroundStyle(ShroviaColors.textSecondary)
                            .lineLimit(1)
                    }

                    Spacer(minLength: 8)

                    Button {
                        ShroviaHaptics.medium()
                        audio.togglePlayPause()
                    } label: {
                        Image(systemName: audio.isPlaying ? "pause.fill" : "play.fill")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(audio.isPlaying ? ShroviaColors.onAccentSecondary : ShroviaColors.onAccentPrimary)
                            .frame(width: 36, height: 36)
                            .background(
                                Circle()
                                    .fill(audio.isPlaying ? ShroviaColors.accentSecondary : ShroviaColors.accentPrimary)
                            )
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, ShroviaSpacing.sm)
                .frame(height: 54)
            }
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: ShroviaRadius.miniPlayer, style: .continuous))
            .background(
                RoundedRectangle(cornerRadius: ShroviaRadius.miniPlayer, style: .continuous)
                    .fill(ShroviaColors.bgSurface.opacity(0.86))
            )
            .clipShape(RoundedRectangle(cornerRadius: ShroviaRadius.miniPlayer, style: .continuous))
            .specularRim(cornerRadius: ShroviaRadius.miniPlayer)
            .shadow(color: .black.opacity(0.45), radius: 16, y: 8)
        }
        .buttonStyle(.plain)
    }
}
