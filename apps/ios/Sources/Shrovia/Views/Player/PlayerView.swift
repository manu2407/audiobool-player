import AVKit
import SwiftUI
import ShroviaCore

private struct AirPlayRoutePicker: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.tintColor = UIColor(red: 0.93, green: 0.95, blue: 1.0, alpha: 1.0)
        picker.activeTintColor = UIColor(red: 0.42, green: 0.62, blue: 1.0, alpha: 1.0)
        picker.prioritizesVideoDevices = false
        return picker
    }

    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}

private enum CoverTapZone {
    case rewind
    case playPause
    case forward
}

public struct PlayerView: View {
    @Bindable var store: AppStore
    @State private var isScrubbing = false
    @State private var scrubValue: Double = 0
    @State private var coverAccent: Color = ShroviaColors.accentPrimary

    @State private var showZoneHints = false
    @State private var activeFlashZone: CoverTapZone?
    @State private var isTouchLocked = false

    @State private var showChapters = false
    @State private var showBookmarks = false
    @State private var showSleepTimer = false
    @State private var showSpeedSheet = false

    public var body: some View {
        NavigationStack {
            ZStack {
                backgroundLayer

                if let book = store.audio.currentBook {
                    VStack(spacing: 0) {
                        topUtilityBar(book: book)

                        VStack(alignment: .leading, spacing: 0) {
                            titleHeader(book: book)
                                .padding(.top, 6)

                            Spacer(minLength: 14)

                            interactiveCoverStage(book: book)

                            Spacer(minLength: 16)

                            scrubberSection(book: book)

                            Spacer(minLength: 14)

                            chapterSelectorCard
                        }
                        .padding(.horizontal, ShroviaSpacing.lg)
                        .padding(.bottom, 102)
                    }
                    .onAppear {
                        triggerOpeningZoneHints()
                    }
                    .onChange(of: book.id) { _, _ in
                        triggerOpeningZoneHints()
                    }
                } else {
                    emptyPlayerState
                }
            }
            .navigationBarHidden(true)
            .sheet(isPresented: $showChapters) {
                chaptersSheet
            }
            .sheet(isPresented: $showBookmarks) {
                bookmarksSheet
            }
            .sheet(isPresented: $showSleepTimer) {
                sleepTimerSheet
            }
            .sheet(isPresented: $showSpeedSheet) {
                speedSheet
            }
        }
    }

    private func triggerOpeningZoneHints() {
        withAnimation(.easeIn(duration: 0.2)) {
            showZoneHints = true
        }
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(2.4))
            withAnimation(.easeOut(duration: 0.6)) {
                showZoneHints = false
            }
        }
    }

    private func flashZone(_ zone: CoverTapZone) {
        withAnimation(.easeOut(duration: 0.12)) {
            activeFlashZone = zone
        }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(450))
            withAnimation(.easeOut(duration: 0.25)) {
                if activeFlashZone == zone {
                    activeFlashZone = nil
                }
            }
        }
    }

    private var backgroundLayer: some View {
        let strength = store.audio.isPlaying ? 0.30 : 0.16
        return ZStack(alignment: .top) {
            ShroviaColors.bgBase.ignoresSafeArea()
            if let book = store.audio.currentBook {
                Color.clear
                    .overlay {
                        BookCoverView(book: book, size: nil, cornerRadius: 0)
                            .blur(radius: 55)
                            .opacity(0.14)
                    }
                    .ignoresSafeArea()
            }
            RadialGradient(
                colors: [
                    coverAccent.opacity(strength),
                    ShroviaColors.ambientGlow.opacity(0.14),
                    .clear,
                ],
                center: .init(x: 0.5, y: 0.30),
                startRadius: 24,
                endRadius: 400
            )
            .ignoresSafeArea()
            .animation(.easeInOut(duration: 0.35), value: store.audio.isPlaying)
            .animation(.easeInOut(duration: 0.35), value: coverAccent)
        }
    }

    private func topUtilityBar(book: BookSummary) -> some View {
        HStack(spacing: 10) {
            Button {
                ShroviaHaptics.light()
                store.selectedTab = .home
            } label: {
                Image(systemName: "chevron.down")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(ShroviaColors.textPrimary)
                    .frame(width: 36, height: 36)
                    .liquidGlassPill()
            }
            .buttonStyle(.plain)

            Spacer()

            HStack(spacing: 8) {
                Button {
                    ShroviaHaptics.light()
                    showSpeedSheet = true
                } label: {
                    Text(String(format: "%.2gx", store.audio.playbackSpeed))
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(ShroviaColors.textPrimary)
                        .tabularTime()
                        .padding(.horizontal, 14)
                        .frame(height: 36)
                        .liquidGlassPill()
                }
                .buttonStyle(.plain)
                .disabled(isTouchLocked)
                .opacity(isTouchLocked ? 0.45 : 1.0)

                Button {
                    ShroviaHaptics.light()
                    showSleepTimer = true
                } label: {
                    Image(systemName: "moon.fill")
                        .font(.system(size: 13))
                        .foregroundStyle(store.audio.sleepTimer == .off ? ShroviaColors.textPrimary : ShroviaColors.accentSecondary)
                        .frame(width: 36, height: 36)
                        .liquidGlassPill()
                }
                .buttonStyle(.plain)
                .disabled(isTouchLocked)
                .opacity(isTouchLocked ? 0.45 : 1.0)

                Button {
                    ShroviaHaptics.success()
                    store.audio.addBookmarkAtCurrentPosition()
                    showBookmarks = true
                } label: {
                    Image(systemName: "bookmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(ShroviaColors.textPrimary)
                        .frame(width: 36, height: 36)
                        .liquidGlassPill()
                }
                .buttonStyle(.plain)
                .disabled(isTouchLocked)
                .opacity(isTouchLocked ? 0.45 : 1.0)

                Button {
                    ShroviaHaptics.medium()
                    withAnimation(.easeOut(duration: 0.15)) {
                        isTouchLocked.toggle()
                    }
                } label: {
                    Image(systemName: isTouchLocked ? "lock.fill" : "lock.open")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(isTouchLocked ? ShroviaColors.accentSecondary : ShroviaColors.textPrimary)
                        .frame(width: 36, height: 36)
                        .liquidGlassPill()
                }
                .buttonStyle(.plain)

                AirPlayRoutePicker()
                    .frame(width: 36, height: 36)
                    .liquidGlassPill()
            }

            Spacer()

            Menu {
                Button {
                    showChapters = true
                } label: {
                    Label("Chapters", systemImage: "book")
                }
                Button {
                    showBookmarks = true
                } label: {
                    Label("Bookmarks", systemImage: "bookmark")
                }
                Button {
                    triggerOpeningZoneHints()
                } label: {
                    Label("Show Tap Zones", systemImage: "hand.tap")
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(ShroviaColors.textPrimary)
                    .frame(width: 36, height: 36)
                    .liquidGlassPill()
            }
        }
        .padding(.horizontal, ShroviaSpacing.lg)
        .padding(.vertical, 8)
    }

    private func titleHeader(book: BookSummary) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(book.series ?? book.title)
                .font(.system(size: 24, weight: .bold, design: .serif))
                .foregroundStyle(ShroviaColors.textPrimary)
                .lineLimit(2)

            if book.series != nil {
                Text(book.title)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(ShroviaColors.textPrimary.opacity(0.92))
                    .lineLimit(1)
            }

            let byline = [
                "By \(book.displayAuthor)",
                book.narrator.map { "Narrated by \($0)" },
            ].compactMap { $0 }.joined(separator: " · ")

            Text(byline)
                .font(.system(size: 12.5))
                .foregroundStyle(ShroviaColors.textSecondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func interactiveCoverStage(book: BookSummary) -> some View {
        ZStack {
            BookCoverView(book: book, size: nil, cornerRadius: ShroviaRadius.card) { accent in
                coverAccent = accent
            }

            // 3 invisible tap zones: Left (Skip Back) | Center (Play/Pause) | Right (Skip Forward)
            GeometryReader { geo in
                let w = geo.size.width
                let sideW = w * 0.27
                let centerW = w * 0.46

                HStack(spacing: 0) {
                    zoneTapSurface(
                        zone: .rewind,
                        width: sideW,
                        color: Color(hex: 0xE5A93C),
                        icon: "gobackward.\(store.skipBackwardSec)",
                        label: "-\(store.skipBackwardSec)s"
                    ) {
                        guard !isTouchLocked else { return }
                        ShroviaHaptics.light()
                        store.audio.skipBackward()
                        flashZone(.rewind)
                    }

                    zoneTapSurface(
                        zone: .playPause,
                        width: centerW,
                        color: ShroviaColors.accentPrimary,
                        icon: store.audio.isPlaying ? "pause.fill" : "play.fill",
                        label: store.audio.isPlaying ? "Pause" : "Play"
                    ) {
                        // Play/Pause remains active even when touch-locked
                        ShroviaHaptics.medium()
                        store.audio.togglePlayPause()
                        flashZone(.playPause)
                    }

                    zoneTapSurface(
                        zone: .forward,
                        width: sideW,
                        color: Color(hex: 0x4EAE87),
                        icon: "goforward.\(store.skipForwardSec)",
                        label: "+\(store.skipForwardSec)s"
                    ) {
                        guard !isTouchLocked else { return }
                        ShroviaHaptics.light()
                        store.audio.skipForward()
                        flashZone(.forward)
                    }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: ShroviaRadius.card, style: .continuous))

            if store.audio.isBuffering {
                ProgressView()
                    .tint(.white)
                    .padding(14)
                    .background(Circle().fill(Color.black.opacity(0.6)))
            }
        }
        .aspectRatio(1, contentMode: .fit)
        .shadow(color: coverAccent.opacity(store.audio.isPlaying ? 0.35 : 0.18), radius: 24, y: 10)
        .shadow(color: .black.opacity(0.55), radius: 20, y: 10)
    }

    private func zoneTapSurface(
        zone: CoverTapZone,
        width: CGFloat,
        color: Color,
        icon: String,
        label: String,
        action: @escaping () -> Void
    ) -> some View {
        let isShowing = showZoneHints || activeFlashZone == zone
        return Button(action: action) {
            ZStack {
                color.opacity(isShowing ? (activeFlashZone == zone ? 0.36 : 0.22) : 0.001)

                if isShowing {
                    VStack(spacing: 6) {
                        Image(systemName: icon)
                            .font(.system(size: zone == .playPause ? 30 : 22, weight: .bold))
                        Text(label)
                            .font(.system(size: 11, weight: .semibold))
                            .tabularTime()
                    }
                    .foregroundStyle(.white)
                    .padding(12)
                    .background(
                        Circle()
                            .fill(Color.black.opacity(0.45))
                            .overlay(Circle().strokeBorder(color.opacity(0.8), lineWidth: 1.5))
                    )
                    .transition(.opacity)
                }
            }
            .frame(width: width)
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func scrubberSection(book: BookSummary) -> some View {
        let total = max(Double(store.audio.durationMs), 1)
        let current = isScrubbing ? scrubValue : Double(store.audio.positionMs)
        let fraction = min(1.0, max(0.0, current / total))
        let pct = Int(fraction * 100)
        let remMs = max(0, store.audio.durationMs - Int64(current))

        return VStack(spacing: 8) {
            GeometryReader { geo in
                let width = max(geo.size.width, 1)
                let thumbX = width * fraction

                ZStack(alignment: .leading) {
                    Capsule()
                        .fill(ShroviaColors.bgElevated)
                        .frame(height: 4)

                    Capsule()
                        .fill(ShroviaColors.accentPrimaryLight)
                        .frame(width: max(4, thumbX), height: 4)

                    Circle()
                        .fill(.white)
                        .frame(width: isScrubbing ? 18 : 14, height: isScrubbing ? 18 : 14)
                        .overlay(Circle().strokeBorder(ShroviaColors.accentPrimaryLight, lineWidth: 2))
                        .shadow(color: ShroviaColors.accentPrimary.opacity(0.65), radius: 6)
                        .offset(x: min(max(0, thumbX - (isScrubbing ? 9 : 7)), width - (isScrubbing ? 18 : 14)))
                }
                .frame(height: 24)
                .contentShape(Rectangle())
                .allowsHitTesting(!isTouchLocked)
                .opacity(isTouchLocked ? 0.55 : 1.0)
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            guard !isTouchLocked else { return }
                            isScrubbing = true
                            let pct = min(1.0, max(0.0, value.location.x / width))
                            scrubValue = pct * total
                        }
                        .onEnded { _ in
                            guard !isTouchLocked else { return }
                            ShroviaHaptics.light()
                            store.audio.seek(toGlobalMs: Int64(scrubValue))
                            isScrubbing = false
                        }
                )
            }
            .frame(height: 24)

            HStack {
                Text(TimeFormat.clock(ms: Int64(current)))
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(ShroviaColors.textPrimary)
                    .tabularTime()

                Spacer()

                Text("-\(TimeFormat.clock(ms: remMs))")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(ShroviaColors.textMuted)
                    .tabularTime()
            }

            HStack(spacing: 6) {
                Circle()
                    .trim(from: 0, to: max(0.08, fraction))
                    .stroke(ShroviaColors.accentPrimaryLight, style: StrokeStyle(lineWidth: 2, lineCap: .round))
                    .frame(width: 11, height: 11)
                    .rotationEffect(.degrees(-90))
                    .padding(2)

                Text("\(pct)% Completed")
                    .tabularTime()

                Text("·")

                Image(systemName: "clock")
                    .font(.system(size: 11))

                Text("\(TimeFormat.durationShort(ms: remMs)) left of \(TimeFormat.durationShort(ms: store.audio.durationMs))")
                    .tabularTime()

                if let segInfo = store.audio.segmentSummary {
                    Text("·")
                    Text(segInfo)
                        .foregroundStyle(ShroviaColors.textMuted)
                        .tabularTime()
                }
            }
            .font(.system(size: 11.5))
            .foregroundStyle(ShroviaColors.textSecondary)
            .lineLimit(1)
            .minimumScaleFactor(0.85)
            .frame(maxWidth: .infinity, alignment: .center)
        }
    }

    @ViewBuilder
    private var chapterSelectorCard: some View {
        let totalChapters = store.audio.chapters.count
        let chapterNum = (store.audio.currentChapter?.index ?? 0) + 1
        let chapterTitle = store.audio.currentChapter?.title ?? "Chapters"

        Button {
            ShroviaHaptics.light()
            showChapters = true
        } label: {
            HStack(spacing: 10) {
                if totalChapters > 0 {
                    Text("Ch. \(chapterNum) / \(totalChapters)")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                        .tabularTime()
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .liquidGlassPill()
                }

                Text(chapterTitle)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(ShroviaColors.textPrimary)
                    .lineLimit(1)

                Spacer(minLength: 4)

                Image(systemName: "chevron.down")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(ShroviaColors.textSecondary)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .shroviaCard(cornerRadius: 16)
        }
        .buttonStyle(.plain)
        .disabled(isTouchLocked)
        .opacity(isTouchLocked ? 0.55 : 1.0)
    }

    private var emptyPlayerState: some View {
        VStack(spacing: ShroviaSpacing.md) {
            Image(systemName: "headphones")
                .font(.system(size: 44))
                .foregroundStyle(ShroviaColors.accentPrimaryLight)
            Text("Nothing Playing")
                .font(.system(size: 22, weight: .semibold, design: .serif))
                .foregroundStyle(ShroviaColors.textPrimary)
            Text("Pick an audiobook from your Library to begin listening.")
                .font(.system(size: 14))
                .foregroundStyle(ShroviaColors.textSecondary)
                .multilineTextAlignment(.center)
            Button {
                store.selectedTab = .library
            } label: {
                Text("Open Library")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 10)
                    .background(Capsule().fill(ShroviaColors.accentPrimary))
            }
            .buttonStyle(.plain)
        }
        .padding(ShroviaSpacing.xl)
    }

    private var chaptersSheet: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 10) {
                    if store.audio.chapters.isEmpty {
                        Text("No chapter markers available for this book.")
                            .foregroundStyle(ShroviaColors.textSecondary)
                            .padding(.top, 32)
                    } else {
                        LazyVStack(spacing: 8) {
                            ForEach(store.audio.chapters) { chapter in
                                let isCurrent = store.audio.currentChapter?.id == chapter.id
                                Button {
                                    ShroviaHaptics.light()
                                    store.audio.jumpToChapter(chapter)
                                    showChapters = false
                                } label: {
                                    HStack(spacing: 12) {
                                        Text("\(chapter.index + 1)")
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundStyle(isCurrent ? .white : ShroviaColors.textSecondary)
                                            .tabularTime()
                                            .frame(width: 30, height: 30)
                                            .background(Circle().fill(isCurrent ? ShroviaColors.accentPrimary : ShroviaColors.bgElevated))

                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(chapter.title)
                                                .font(.system(size: 14, weight: isCurrent ? .semibold : .medium))
                                                .foregroundStyle(isCurrent ? ShroviaColors.accentPrimaryLight : ShroviaColors.textPrimary)
                                                .lineLimit(2)
                                                .multilineTextAlignment(.leading)
                                            Text(TimeFormat.clock(ms: chapter.startMs))
                                                .font(.system(size: 11.5))
                                                .foregroundStyle(ShroviaColors.textMuted)
                                                .tabularTime()
                                        }
                                        Spacer()
                                        if isCurrent {
                                            Image(systemName: "waveform")
                                                .foregroundStyle(ShroviaColors.accentPrimaryLight)
                                        }
                                    }
                                    .padding(12)
                                    .shroviaCard(cornerRadius: 14, highlighted: isCurrent)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
                .padding(ShroviaSpacing.md)
            }
            .background(ShroviaColors.bgBase.opacity(0.92).ignoresSafeArea())
            .navigationTitle("Chapters")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { showChapters = false }
                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationBackground(.ultraThinMaterial)
    }

    private var bookmarksSheet: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    Button {
                        ShroviaHaptics.success()
                        store.audio.addBookmarkAtCurrentPosition()
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "bookmark.fill")
                            Text("Bookmark \(TimeFormat.clock(ms: store.audio.positionMs))")
                                .fontWeight(.semibold)
                                .tabularTime()
                        }
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(Capsule().fill(ShroviaColors.accentPrimary))
                    }
                    .buttonStyle(.plain)

                    if store.audio.bookmarks.isEmpty {
                        Text("No bookmarks yet.")
                            .font(.system(size: 14))
                            .foregroundStyle(ShroviaColors.textSecondary)
                            .padding(.top, 24)
                    } else {
                        LazyVStack(spacing: 8) {
                            ForEach(store.audio.bookmarks) { bm in
                                HStack(spacing: 12) {
                                    Button {
                                        ShroviaHaptics.light()
                                        store.audio.seek(toGlobalMs: bm.positionMs)
                                        showBookmarks = false
                                    } label: {
                                        HStack {
                                            VStack(alignment: .leading, spacing: 2) {
                                                Text(bm.title)
                                                    .font(.system(size: 14, weight: .medium))
                                                    .foregroundStyle(ShroviaColors.textPrimary)
                                                Text(TimeFormat.clock(ms: bm.positionMs))
                                                    .font(.system(size: 12))
                                                    .foregroundStyle(ShroviaColors.accentPrimaryLight)
                                                    .tabularTime()
                                            }
                                            Spacer()
                                        }
                                    }
                                    .buttonStyle(.plain)

                                    Button {
                                        ShroviaHaptics.light()
                                        store.audio.removeBookmark(bm)
                                    } label: {
                                        Image(systemName: "trash")
                                            .font(.system(size: 14))
                                            .foregroundStyle(ShroviaColors.statusError)
                                            .frame(width: 32, height: 32)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(12)
                                .shroviaCard(cornerRadius: 14)
                            }
                        }
                    }
                }
                .padding(ShroviaSpacing.md)
            }
            .background(ShroviaColors.bgBase.opacity(0.92).ignoresSafeArea())
            .navigationTitle("Bookmarks")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { showBookmarks = false }
                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationBackground(.ultraThinMaterial)
    }

    private var sleepTimerSheet: some View {
        let options: [SleepTimerOption] = [.off, .minutes(15), .minutes(30), .minutes(45), .minutes(60), .endOfChapter]
        let columns = [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]
        return NavigationStack {
            VStack(spacing: 16) {
                LazyVGrid(columns: columns, spacing: 10) {
                    ForEach(options, id: \.label) { opt in
                        let isSelected = store.audio.sleepTimer == opt
                        Button {
                            ShroviaHaptics.light()
                            store.audio.setSleepTimer(opt)
                            showSleepTimer = false
                        } label: {
                            HStack {
                                Image(systemName: opt == .off ? "moon" : "moon.zzz.fill")
                                    .font(.system(size: 14))
                                    .foregroundStyle(isSelected ? ShroviaColors.accentPrimaryLight : ShroviaColors.textSecondary)
                                Text(opt.label)
                                    .font(.system(size: 14, weight: isSelected ? .semibold : .medium))
                                    .foregroundStyle(ShroviaColors.textPrimary)
                                Spacer()
                                if isSelected {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 14)
                            .shroviaCard(cornerRadius: 16, highlighted: isSelected)
                        }
                        .buttonStyle(.plain)
                    }
                }
                Spacer()
            }
            .padding(ShroviaSpacing.md)
            .background(ShroviaColors.bgBase.opacity(0.92).ignoresSafeArea())
            .navigationTitle("Sleep Timer")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { showSleepTimer = false }
                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                }
            }
        }
        .presentationDetents([.height(340)])
        .presentationBackground(.ultraThinMaterial)
    }

    private var speedSheet: some View {
        let speeds: [Double] = [0.75, 1.0, 1.15, 1.25, 1.5, 1.75, 2.0, 2.5]
        let columns = [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]
        return NavigationStack {
            VStack(spacing: 18) {
                Text(formatSpeed(store.audio.playbackSpeed))
                    .font(.system(size: 34, weight: .bold))
                    .foregroundStyle(ShroviaColors.accentPrimaryLight)
                    .tabularTime()

                Slider(
                    value: Binding(
                        get: { store.audio.playbackSpeed },
                        set: { store.audio.setSpeed(($0 * 20).rounded() / 20) }
                    ),
                    in: 0.5...3.0,
                    step: 0.05
                )
                .tint(ShroviaColors.accentPrimary)
                .padding(.horizontal, 4)

                LazyVGrid(columns: columns, spacing: 10) {
                    ForEach(speeds, id: \.self) { speed in
                        let isSelected = abs(store.audio.playbackSpeed - speed) < 0.01
                        Button {
                            ShroviaHaptics.light()
                            store.audio.setSpeed(speed)
                        } label: {
                            Text(formatSpeed(speed))
                                .font(.system(size: 13, weight: isSelected ? .bold : .medium))
                                .foregroundStyle(isSelected ? .white : ShroviaColors.textPrimary)
                                .tabularTime()
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .shroviaCard(cornerRadius: 14, highlighted: isSelected)
                        }
                        .buttonStyle(.plain)
                    }
                }
                Spacer()
            }
            .padding(ShroviaSpacing.md)
            .background(ShroviaColors.bgBase.opacity(0.92).ignoresSafeArea())
            .navigationTitle("Playback Speed")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { showSpeedSheet = false }
                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                }
            }
        }
        .presentationDetents([.height(340)])
        .presentationBackground(.ultraThinMaterial)
    }

    private func formatSpeed(_ speed: Double) -> String {
        if speed.truncatingRemainder(dividingBy: 1) == 0 {
            return "\(Int(speed))x"
        }
        let rounded = (speed * 100).rounded() / 100
        if (rounded * 10).truncatingRemainder(dividingBy: 1) == 0 {
            return String(format: "%.1fx", rounded)
        }
        return String(format: "%.2fx", rounded)
    }
}
