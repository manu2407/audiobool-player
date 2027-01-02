import SwiftUI
import ShroviaCore

private struct HomeSeriesGroup: Identifiable {
    let id: String
    let name: String
    let books: [BookSummary]
    let activeBook: BookSummary
    let progress: Double
}

public struct HomeView: View {
    @Bindable var store: AppStore
    @State private var selectedSeries: HomeSeriesGroup?

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    headerSection

                    if store.books.isEmpty {
                        emptyStateCard
                    } else {
                        if let heroBook = heroBook {
                            heroResumeCard(book: heroBook)
                        }

                        if !homeSeries.isEmpty {
                            HStack {
                                Text("Your Series")
                                    .font(.system(size: 16, weight: .bold))
                                    .foregroundStyle(ShroviaColors.textPrimary)
                                Spacer()
                                Button {
                                    ShroviaHaptics.light()
                                    store.selectedTab = .library
                                } label: {
                                    Text("See All")
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                                }
                                .buttonStyle(.plain)
                            }

                            let columns = [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)]
                            LazyVGrid(columns: columns, spacing: 12) {
                                ForEach(homeSeries) { series in
                                    homeSeriesCard(series: series)
                                }
                            }
                        }

                        if !recentBooks.isEmpty {
                            HStack {
                                Text("Recently Added")
                                    .font(.system(size: 16, weight: .bold))
                                    .foregroundStyle(ShroviaColors.textPrimary)
                                Spacer()
                                Button {
                                    ShroviaHaptics.light()
                                    store.selectedTab = .library
                                } label: {
                                    Text("Browse")
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                                }
                                .buttonStyle(.plain)
                            }

                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 12) {
                                    ForEach(recentBooks) { book in
                                        homeSingleCard(book: book)
                                            .frame(width: 152)
                                    }
                                }
                            }
                        }

                        statsRow
                    }
                }
                .padding(.horizontal, ShroviaSpacing.lg)
                .padding(.top, ShroviaSpacing.md)
                .padding(.bottom, 150)
            }
            .background(ShroviaColors.bgBase.ignoresSafeArea())
            .refreshable {
                await store.syncLibrary(force: true)
            }
            .navigationBarHidden(true)
            .sheet(item: $selectedSeries) { series in
                seriesSheet(series: series)
            }
        }
    }

    private var sessionLabel: String {
        let hour = Calendar.current.component(.hour, from: Date())
        switch hour {
        case 5...11: return "MORNING SESSION"
        case 12...16: return "AFTERNOON SESSION"
        case 17...20: return "EVENING SESSION"
        default: return "NIGHT SESSION"
        }
    }

    private var heroBook: BookSummary? {
        store.continueListeningBooks.first ?? store.books.max(by: { $0.addedAtMs < $1.addedAtMs })
    }

    private var homeSeries: [HomeSeriesGroup] {
        let grouped = Dictionary(grouping: store.books.filter { !($0.series ?? "").isEmpty }) {
            $0.series!.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return grouped.map { name, group in
            let sorted = group.sorted {
                ($0.seriesPosition ?? Double.greatestFiniteMagnitude) < ($1.seriesPosition ?? Double.greatestFiniteMagnitude)
            }
            let active = sorted.max {
                (store.resumes[$0.id]?.updatedAtMs ?? 0) < (store.resumes[$1.id]?.updatedAtMs ?? 0)
            } ?? sorted[0]
            let totalDur = sorted.reduce(Int64(0)) { $0 + max(0, $1.durationMs) }
            let totalPos = sorted.reduce(Int64(0)) { $0 + max(0, store.resumes[$1.id]?.positionMs ?? 0) }
            let pct = totalDur > 0 ? min(1.0, max(0.0, Double(totalPos) / Double(totalDur))) : 0.0
            return HomeSeriesGroup(id: name, name: name, books: sorted, activeBook: active, progress: pct)
        }
        .sorted { lhs, rhs in
            let lUpdated = lhs.books.map { store.resumes[$0.id]?.updatedAtMs ?? 0 }.max() ?? 0
            let rUpdated = rhs.books.map { store.resumes[$0.id]?.updatedAtMs ?? 0 }.max() ?? 0
            if lUpdated != rUpdated { return lUpdated > rUpdated }
            let lAdded = lhs.books.map(\.addedAtMs).max() ?? 0
            let rAdded = rhs.books.map(\.addedAtMs).max() ?? 0
            return lAdded > rAdded
        }
        .prefix(6)
        .map { $0 }
    }

    private var recentBooks: [BookSummary] {
        Array(store.books.sorted {
            let lUp = store.resumes[$0.id]?.updatedAtMs ?? 0
            let rUp = store.resumes[$1.id]?.updatedAtMs ?? 0
            if lUp != rUp { return lUp > rUp }
            return $0.addedAtMs > $1.addedAtMs
        }.prefix(12))
    }

    private var headerSection: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Text(sessionLabel)
                    .font(.system(size: 11, weight: .bold))
                    .tracking(1.0)
                    .foregroundStyle(ShroviaColors.accentPrimary)
                Text("Home")
                    .font(.system(size: 34, weight: .bold, design: .serif))
                    .foregroundStyle(ShroviaColors.textPrimary)
            }

            Spacer()

            Button {
                ShroviaHaptics.light()
                Task { await store.testAndSyncKestrel() }
            } label: {
                ZStack {
                    Circle()
                        .fill(ShroviaColors.bgCard)
                        .frame(width: 40, height: 40)
                        .overlay(Circle().strokeBorder(ShroviaColors.borderSubtle, lineWidth: 1))
                    Image(systemName: store.isSyncing ? "arrow.triangle.2.circlepath" : "waveform")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(ShroviaColors.accentPrimary)
                }
            }
            .buttonStyle(.plain)
        }
    }

    private func heroResumeCard(book: BookSummary) -> some View {
        let resume = store.resumes[book.id]
        let posMs = max(0, resume?.positionMs ?? 0)
        let durMs = max(resume?.durationMs ?? book.durationMs, 1)
        let progress = min(1.0, max(0.0, Double(posMs) / Double(durMs)))
        let remainingMs = max(0, durMs - posMs)

        return VStack(spacing: 16) {
            HStack(spacing: 16) {
                BookCoverView(book: book, size: 88, cornerRadius: 16)
                    .shadow(color: .black.opacity(0.45), radius: 8, y: 4)

                VStack(alignment: .leading, spacing: 4) {
                    Text(posMs > 0 ? "CONTINUE" : "UP NEXT")
                        .font(.system(size: 11, weight: .bold))
                        .tracking(0.8)
                        .foregroundStyle(ShroviaColors.accentPrimary)

                    Text(book.title)
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(.white)
                        .lineLimit(2)

                    Text(book.author ?? book.series ?? "Audiobook")
                        .font(.system(size: 12))
                        .foregroundStyle(ShroviaColors.textSecondary)
                        .lineLimit(1)

                    Text(
                        posMs > 0
                        ? "\(Int(progress * 100))% · \(TimeFormat.durationShort(ms: remainingMs)) left"
                        : TimeFormat.durationShort(ms: book.durationMs)
                    )
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(ShroviaColors.textPrimary.opacity(0.85))
                    .tabularTime()
                }

                Spacer(minLength: 4)

                Button {
                    ShroviaHaptics.medium()
                    Task { await store.playBook(book, resumeMs: posMs) }
                } label: {
                    Image(systemName: "play.fill")
                        .font(.system(size: 20, weight: .bold))
                        .foregroundStyle(ShroviaColors.onAccentPrimary)
                        .frame(width: 48, height: 48)
                        .background(Circle().fill(ShroviaColors.accentPrimary))
                }
                .buttonStyle(.plain)
            }

            ProgressView(value: progress)
                .tint(ShroviaColors.accentPrimary)
        }
        .padding(20)
        .background {
            ZStack {
                BookCoverView(book: book, size: nil, cornerRadius: ShroviaRadius.card)
                    .blur(radius: 30)
                    .opacity(0.45)
                LinearGradient(
                    stops: [
                        .init(color: Color(hex: 0x0B101A, opacity: 0.78), location: 0.0),
                        .init(color: Color(hex: 0x0B101A, opacity: 0.92), location: 1.0),
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: ShroviaRadius.card, style: .continuous))
        .specularRim(cornerRadius: ShroviaRadius.card)
        .shadow(color: .black.opacity(0.45), radius: 12, y: 6)
    }

    private func homeSeriesCard(series: HomeSeriesGroup) -> some View {
        homeGlassGridCard(
            book: series.activeBook,
            badgeText: "\(series.books.count) \(series.books.count == 1 ? "Book" : "Books")",
            title: series.name,
            subtitle: "\(Int(series.progress * 100))% · \(series.activeBook.title)",
            progress: series.progress
        ) {
            ShroviaHaptics.light()
            selectedSeries = series
        }
    }

    private func homeSingleCard(book: BookSummary) -> some View {
        let resume = store.resumes[book.id]
        let posMs = max(0, resume?.positionMs ?? 0)
        let progress = book.durationMs > 0 ? min(1.0, max(0.0, Double(posMs) / Double(book.durationMs))) : 0.0
        return homeGlassGridCard(
            book: book,
            badgeText: book.isLocal ? "Local" : "Stream",
            title: book.title,
            subtitle: posMs > 0
                ? "\(Int(progress * 100))% · \(TimeFormat.durationShort(ms: book.durationMs))"
                : TimeFormat.durationShort(ms: book.durationMs),
            progress: progress
        ) {
            ShroviaHaptics.medium()
            Task { await store.playBook(book, resumeMs: posMs) }
        }
    }

    private func homeGlassGridCard(
        book: BookSummary,
        badgeText: String,
        title: String,
        subtitle: String,
        progress: Double,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .topTrailing) {
                    BookCoverView(book: book, size: nil, cornerRadius: 14)

                    Text(badgeText)
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(Color.black.opacity(0.52)))
                        .overlay(Capsule().strokeBorder(Color.white.opacity(0.35), lineWidth: 1))
                        .padding(8)
                }

                Spacer().frame(height: 8)

                ProgressView(value: progress)
                    .tint(ShroviaColors.accentPrimary)

                Spacer().frame(height: 7)

                Text(title)
                    .font(.system(size: 14, weight: .bold))
                    .foregroundStyle(.white)
                    .lineLimit(1)

                Text(subtitle)
                    .font(.system(size: 11))
                    .foregroundStyle(ShroviaColors.textSecondary)
                    .lineLimit(1)
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: ShroviaRadius.card, style: .continuous)
                    .fill(ShroviaColors.bgCard.opacity(0.90))
            )
            .specularRim(cornerRadius: ShroviaRadius.card)
            .shadow(color: .black.opacity(0.40), radius: 10, y: 5)
        }
        .buttonStyle(.plain)
    }

    private var statsRow: some View {
        let totalHours = Int(store.resumes.values.reduce(Int64(0)) { $0 + max(0, $1.positionMs) } / 3_600_000)
        let finishedCount = store.books.filter {
            $0.durationMs > 0 && (store.resumes[$0.id]?.positionMs ?? 0) >= Int64(Double($0.durationMs) * 0.95)
        }.count
        let inProgressCount = store.books.filter {
            let pos = store.resumes[$0.id]?.positionMs ?? 0
            return pos > 0 && ($0.durationMs <= 0 || pos < Int64(Double($0.durationMs) * 0.95))
        }.count

        return HStack(spacing: 10) {
            statTile(value: "\(totalHours)h", label: "Listened")
            statTile(value: "\(inProgressCount)", label: "Active")
            statTile(value: "\(finishedCount)", label: "Finished")
            statTile(value: "\(store.books.count)", label: "Library")
        }
    }

    private func statTile(value: String, label: String) -> some View {
        VStack(spacing: 4) {
            Text(value)
                .font(.system(size: 18, weight: .bold))
                .foregroundStyle(ShroviaColors.textPrimary)
                .tabularTime()
            Text(label)
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(ShroviaColors.textMuted)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .shroviaCard(cornerRadius: 16)
    }

    private func seriesSheet(series: HomeSeriesGroup) -> some View {
        NavigationStack {
            List {
                ForEach(series.books) { book in
                    let posMs = max(0, store.resumes[book.id]?.positionMs ?? 0)
                    let pct = book.durationMs > 0 ? Int((Double(posMs) / Double(book.durationMs)) * 100) : 0
                    Button {
                        selectedSeries = nil
                        Task { await store.playBook(book, resumeMs: posMs) }
                    } label: {
                        HStack(spacing: 12) {
                            BookCoverView(book: book, size: 44, cornerRadius: 8)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(book.title)
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(ShroviaColors.textPrimary)
                                    .lineLimit(1)
                                Text("\(pct)% · \(TimeFormat.durationShort(ms: book.durationMs))")
                                    .font(.system(size: 11))
                                    .foregroundStyle(ShroviaColors.textMuted)
                                    .tabularTime()
                            }
                            Spacer()
                            Image(systemName: "play.fill")
                                .foregroundStyle(ShroviaColors.accentPrimary)
                        }
                    }
                }
            }
            .navigationTitle(series.name)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { selectedSeries = nil }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private var emptyStateCard: some View {
        VStack(alignment: .leading, spacing: ShroviaSpacing.sm) {
            Image(systemName: "server.rack")
                .font(.system(size: 28))
                .foregroundStyle(ShroviaColors.accentPrimaryLight)

            Text("Connect to your Kestrel server")
                .font(.system(size: 20, weight: .semibold, design: .serif))
                .foregroundStyle(ShroviaColors.textPrimary)

            Text("Stream your audiobook library directly over Tailscale or LAN with chapter markers and multi-track resume.")
                .font(.system(size: 14))
                .foregroundStyle(ShroviaColors.textSecondary)

            HStack(spacing: ShroviaSpacing.sm) {
                Button {
                    Task { await store.testAndSyncKestrel() }
                } label: {
                    Text("Sync Kestrel")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: ShroviaRadius.md).fill(ShroviaColors.accentPrimary))
                }
                .buttonStyle(.plain)

                Button {
                    store.selectedTab = .settings
                } label: {
                    Text("Server Settings")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(ShroviaColors.textPrimary)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: ShroviaRadius.md).fill(ShroviaColors.bgElevated))
                }
                .buttonStyle(.plain)
            }
            .padding(.top, 4)
        }
        .padding(ShroviaSpacing.lg)
        .frame(maxWidth: .infinity, alignment: .leading)
        .shroviaCard()
    }
}
