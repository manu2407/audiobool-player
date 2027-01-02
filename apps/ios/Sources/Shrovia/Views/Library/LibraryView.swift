import SwiftUI
import ShroviaCore
import UniformTypeIdentifiers

private enum LibraryCategory: String, CaseIterable, Identifiable {
    case stream = "Stream"
    case all = "All"

    var id: String { rawValue }
}

private enum SeriesBookFilter: String, CaseIterable, Identifiable {
    case all = "All"
    case inProgress = "In Progress"
    case completed = "Completed"
    case unplayed = "Unplayed"

    var id: String { rawValue }
}

private struct LibrarySeriesGroup: Identifiable {
    let id: String
    let name: String
    let books: [BookSummary]
    let totalDurationMs: Int64
    let totalSizeBytes: Int64
}

public struct LibraryView: View {
    @Bindable var store: AppStore
    @State private var category: LibraryCategory = .stream
    @State private var isGridView = false
    @State private var selectedSeriesName: String?
    @State private var seriesFilter: SeriesBookFilter = .all
    @State private var seriesSortReversed = false
    @State private var seriesGlowColor: Color = ShroviaColors.accentPrimary
    @State private var showFileImporter = false
    @State private var selectedBook: BookSummary?

    private var isInSeriesDetail: Bool {
        category == .stream &&
        store.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
        selectedSeriesName != nil
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if !isInSeriesDetail {
                    searchAndCategoryBar
                }

                if store.filteredBooks.isEmpty {
                    Spacer()
                    ContentUnavailableView(
                        store.books.isEmpty ? "No Books Synced" : "No Matches",
                        systemImage: "books.vertical",
                        description: Text(
                            store.books.isEmpty
                            ? "Pull to refresh or configure Kestrel in Settings."
                            : "Try a different title or author."
                        )
                    )
                    Spacer()
                } else if category == .stream && store.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    streamGroupedContent
                } else {
                    ScrollView {
                        if isGridView {
                            gridContent(books: store.filteredBooks)
                        } else {
                            listContent(books: store.filteredBooks)
                        }
                    }
                    .refreshable {
                        await store.syncLibrary(force: true)
                    }
                }
            }
            .background(
                ZStack(alignment: .top) {
                    ShroviaColors.bgBase.ignoresSafeArea()
                    if isInSeriesDetail {
                        RadialGradient(
                            colors: [seriesGlowColor.opacity(0.28), ShroviaColors.accentPrimary.opacity(0.08), .clear],
                            center: .init(x: 0.5, y: 0.18),
                            startRadius: 20,
                            endRadius: 360
                        )
                        .ignoresSafeArea()
                    }
                }
            )
            .navigationTitle(isInSeriesDetail ? "" : "Library")
            .navigationBarHidden(isInSeriesDetail)
            .toolbar {
                if !isInSeriesDetail {
                    ToolbarItem(placement: .topBarTrailing) {
                        HStack(spacing: 12) {
                            Button {
                                ShroviaHaptics.light()
                                showFileImporter = true
                            } label: {
                                Image(systemName: "folder.badge.plus")
                                    .foregroundStyle(ShroviaColors.accentPrimaryLight)
                            }
                            if category == .all || !store.searchQuery.isEmpty {
                                Button {
                                    ShroviaHaptics.light()
                                    withAnimation(.easeOut(duration: 0.15)) {
                                        isGridView.toggle()
                                    }
                                } label: {
                                    Image(systemName: isGridView ? "list.bullet" : "square.grid.2x2")
                                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                                }
                            }
                        }
                    }
                }
            }
            .fileImporter(
                isPresented: $showFileImporter,
                allowedContentTypes: [.audio, .mpeg4Audio, .mp3],
                allowsMultipleSelection: true
            ) { result in
                if case .success(let urls) = result {
                    Task { await store.importLocalAudioFiles(urls) }
                }
            }
            .sheet(item: $selectedBook) { book in
                BookDetailSheet(book: book, store: store)
            }
            .onChange(of: category) { _, newValue in
                if newValue != .stream {
                    selectedSeriesName = nil
                }
            }
        }
    }

    private var groupedSeries: [LibrarySeriesGroup] {
        let withSeries = store.books.filter { !($0.series ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        let grouped = Dictionary(grouping: withSeries) { $0.series!.trimmingCharacters(in: .whitespacesAndNewlines) }
        let groups = grouped.map { name, books in
            let ordered = books.sorted { lhs, rhs in
                let lp = lhs.seriesPosition ?? Double.greatestFiniteMagnitude
                let rp = rhs.seriesPosition ?? Double.greatestFiniteMagnitude
                if lp != rp { return lp < rp }
                return lhs.title.localizedCaseInsensitiveCompare(rhs.title) == .orderedAscending
            }
            let totalDur = ordered.reduce(Int64(0)) { $0 + max(0, $1.durationMs) }
            let totalSize = ordered.reduce(Int64(0)) { $0 + max(0, $1.fileSizeBytes) }
            return LibrarySeriesGroup(id: name, name: name, books: ordered, totalDurationMs: totalDur, totalSizeBytes: totalSize)
        }

        switch store.sortOrder {
        case .recent:
            return groups.sorted { lhs, rhs in
                let lRecent = lhs.books.map { max($0.addedAtMs, store.resumes[$0.id]?.updatedAtMs ?? 0) }.max() ?? 0
                let rRecent = rhs.books.map { max($0.addedAtMs, store.resumes[$0.id]?.updatedAtMs ?? 0) }.max() ?? 0
                if lRecent != rRecent { return lRecent > rRecent }
                return lhs.name.localizedCaseInsensitiveCompare(rhs.name) == .orderedAscending
            }
        case .title:
            return groups.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        case .author:
            return groups.sorted {
                let la = $0.books.first?.displayAuthor ?? ""
                let ra = $1.books.first?.displayAuthor ?? ""
                let cmp = la.localizedCaseInsensitiveCompare(ra)
                return cmp == .orderedSame
                    ? $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending
                    : cmp == .orderedAscending
            }
        case .duration:
            return groups.sorted { $0.totalDurationMs > $1.totalDurationMs }
        }
    }

    private var standaloneBooks: [BookSummary] {
        let standalones = store.books.filter { ($0.series ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        switch store.sortOrder {
        case .recent:
            return standalones.sorted { $0.addedAtMs > $1.addedAtMs }
        case .title:
            return standalones.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .author:
            return standalones.sorted { $0.displayAuthor.localizedCaseInsensitiveCompare($1.displayAuthor) == .orderedAscending }
        case .duration:
            return standalones.sorted { $0.durationMs > $1.durationMs }
        }
    }

    private var searchAndCategoryBar: some View {
        VStack(spacing: ShroviaSpacing.xs) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(ShroviaColors.textMuted)
                TextField("Search title, author, series", text: $store.searchQuery)
                    .foregroundStyle(ShroviaColors.textPrimary)
                    .autocorrectionDisabled()
                if !store.searchQuery.isEmpty {
                    Button {
                        store.searchQuery = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(ShroviaColors.textMuted)
                    }
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(RoundedRectangle(cornerRadius: ShroviaRadius.md).fill(ShroviaColors.bgSurface))
            .overlay(RoundedRectangle(cornerRadius: ShroviaRadius.md).strokeBorder(ShroviaColors.borderSubtle, lineWidth: 1))

            HStack(spacing: 8) {
                ForEach(LibraryCategory.allCases) { cat in
                    let active = category == cat
                    Button {
                        ShroviaHaptics.light()
                        withAnimation(.easeOut(duration: 0.15)) {
                            category = cat
                        }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: cat == .stream ? "cloud" : "square.grid.2x2")
                                .font(.system(size: 11, weight: .semibold))
                            Text(cat.rawValue)
                                .font(.system(size: 12, weight: active ? .bold : .medium))
                        }
                        .foregroundStyle(active ? .white : ShroviaColors.textSecondary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 7)
                        .background(Capsule().fill(active ? ShroviaColors.accentPrimary : ShroviaColors.bgCard))
                    }
                    .buttonStyle(.plain)
                }

                Spacer()

                Menu {
                    ForEach(LibrarySortOrder.allCases) { order in
                        Button {
                            ShroviaHaptics.light()
                            store.sortOrder = order
                        } label: {
                            HStack {
                                Text(order.rawValue)
                                if store.sortOrder == order {
                                    Image(systemName: "checkmark")
                                }
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "arrow.up.arrow.down")
                            .font(.system(size: 11))
                        Text(store.sortOrder.rawValue)
                            .font(.system(size: 12, weight: .medium))
                    }
                    .foregroundStyle(ShroviaColors.accentPrimaryLight)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(ShroviaColors.bgCard))
                    .overlay(Capsule().strokeBorder(ShroviaColors.borderSubtle, lineWidth: 1))
                }
            }
        }
        .padding(.horizontal, ShroviaSpacing.md)
        .padding(.vertical, ShroviaSpacing.xs)
    }

    @ViewBuilder
    private var streamGroupedContent: some View {
        if let sel = selectedSeriesName,
           let activeSeries = groupedSeries.first(where: { $0.name.caseInsensitiveCompare(sel) == .orderedSame }) {
            seriesDetailView(series: activeSeries)
        } else {
            let columns = [GridItem(.flexible(), spacing: 14), GridItem(.flexible(), spacing: 14)]
            ScrollView {
                VStack(alignment: .leading, spacing: ShroviaSpacing.lg) {
                    if !groupedSeries.isEmpty {
                        LazyVGrid(columns: columns, spacing: 16) {
                            ForEach(groupedSeries) { series in
                                seriesGridCard(series: series)
                            }
                        }
                    }

                    if !standaloneBooks.isEmpty {
                        Text("Standalone Streams")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(ShroviaColors.textPrimary)

                        LazyVGrid(columns: columns, spacing: 16) {
                            ForEach(standaloneBooks) { book in
                                standaloneGridCard(book: book)
                            }
                        }
                    }
                }
                .padding(.horizontal, ShroviaSpacing.md)
                .padding(.top, ShroviaSpacing.xs)
                .padding(.bottom, 175)
            }
            .refreshable {
                await store.syncLibrary(force: true)
            }
        }
    }

    private func seriesGridCard(series: LibrarySeriesGroup) -> some View {
        let firstBook = series.books[0]
        let totalPos = series.books.reduce(Int64(0)) { $0 + max(0, store.resumes[$1.id]?.positionMs ?? 0) }
        let progress = series.totalDurationMs > 0
            ? min(1.0, max(0.0, Double(totalPos) / Double(series.totalDurationMs)))
            : 0.0

        return Button {
            ShroviaHaptics.light()
            withAnimation(.easeOut(duration: 0.2)) {
                selectedSeriesName = series.name
            }
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .topTrailing) {
                    BookCoverView(book: firstBook, size: nil, cornerRadius: 14)

                    Text("\(series.books.count) \(series.books.count == 1 ? "Book" : "Books")")
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(Color.black.opacity(0.55)))
                        .overlay(Capsule().strokeBorder(Color.white.opacity(0.35), lineWidth: 1))
                        .padding(8)
                }

                Spacer().frame(height: 8)

                ProgressView(value: progress)
                    .tint(ShroviaColors.accentPrimary)

                Spacer().frame(height: 7)

                Text(series.name)
                    .font(.system(size: 14, weight: .bold))
                    .foregroundStyle(.white)
                    .lineLimit(1)

                Text(firstBook.author ?? "Series Collection")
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
            .shadow(color: .black.opacity(0.38), radius: 10, y: 5)
        }
        .buttonStyle(.plain)
    }

    private func standaloneGridCard(book: BookSummary) -> some View {
        let resume = store.resumes[book.id]
        let progress = resume?.progress ?? 0
        return Button {
            ShroviaHaptics.light()
            selectedBook = book
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .topTrailing) {
                    BookCoverView(book: book, size: nil, cornerRadius: 14)
                    Text(book.format.uppercased())
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(Color.black.opacity(0.55)))
                        .padding(8)
                }
                Spacer().frame(height: 8)
                ProgressView(value: progress)
                    .tint(ShroviaColors.accentPrimary)
                Spacer().frame(height: 7)
                Text(book.title)
                    .font(.system(size: 14, weight: .bold))
                    .foregroundStyle(.white)
                    .lineLimit(1)
                Text(book.displayAuthor)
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
        }
        .buttonStyle(.plain)
    }

    private func seriesDetailView(series: LibrarySeriesGroup) -> some View {
        let activeBook = series.books
            .filter { (store.resumes[$0.id]?.positionMs ?? 0) > 0 }
            .max { (store.resumes[$0.id]?.updatedAtMs ?? 0) < (store.resumes[$1.id]?.updatedAtMs ?? 0) }
            ?? series.books.first

        let activeIndex = activeBook.flatMap { ab in series.books.firstIndex(where: { $0.id == ab.id }) } ?? 0
        let activeResume = activeBook.flatMap { store.resumes[$0.id] }
        let activeRemMs = max(0, (activeBook?.durationMs ?? 0) - (activeResume?.positionMs ?? 0))

        let filteredSeriesBooks: [BookSummary] = {
            let base = seriesSortReversed ? Array(series.books.reversed()) : series.books
            switch seriesFilter {
            case .all:
                return base
            case .inProgress:
                return base.filter {
                    let pos = store.resumes[$0.id]?.positionMs ?? 0
                    return pos > 0 && ($0.durationMs <= 0 || pos < Int64(Double($0.durationMs) * 0.95))
                }
            case .completed:
                return base.filter {
                    $0.durationMs > 0 && (store.resumes[$0.id]?.positionMs ?? 0) >= Int64(Double($0.durationMs) * 0.95)
                }
            case .unplayed:
                return base.filter { (store.resumes[$0.id]?.positionMs ?? 0) <= 0 }
            }
        }()

        let isFav = store.favoriteSeries.contains(series.name)

        return VStack(spacing: 0) {
            // Top Liquid Glass navigation bar
            HStack {
                Button {
                    ShroviaHaptics.light()
                    withAnimation(.easeOut(duration: 0.18)) {
                        selectedSeriesName = nil
                        seriesFilter = .all
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 13, weight: .semibold))
                        Text("Library")
                            .font(.system(size: 14, weight: .medium))
                    }
                    .foregroundStyle(ShroviaColors.textPrimary)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .liquidGlassPill()
                }
                .buttonStyle(.plain)

                Spacer()

                Text("Series Detail")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(ShroviaColors.textPrimary)

                Spacer()

                Menu {
                    Button {
                        Task { await store.syncLibrary(force: true) }
                    } label: {
                        Label("Sync Series", systemImage: "arrow.clockwise")
                    }
                    Button {
                        seriesSortReversed.toggle()
                    } label: {
                        Label(seriesSortReversed ? "Order: Descending" : "Order: Ascending", systemImage: "arrow.up.arrow.down")
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(ShroviaColors.textPrimary)
                        .frame(width: 36, height: 36)
                        .liquidGlassPill()
                }
            }
            .padding(.horizontal, ShroviaSpacing.md)
            .padding(.vertical, 8)

            ScrollView {
                VStack(alignment: .leading, spacing: ShroviaSpacing.md) {
                    // Hero Series Liquid Glass Card
                    VStack(spacing: 14) {
                        HStack(alignment: .top, spacing: 14) {
                            BookCoverView(book: series.books[0], size: 88, cornerRadius: 16) { accent in
                                seriesGlowColor = accent
                            }
                            .shadow(color: .black.opacity(0.45), radius: 10, y: 4)

                            VStack(alignment: .leading, spacing: 5) {
                                Text(series.name)
                                    .font(.system(size: 19, weight: .bold))
                                    .foregroundStyle(ShroviaColors.textPrimary)
                                    .lineLimit(2)

                                Text("By \(series.books[0].displayAuthor)")
                                    .font(.system(size: 13))
                                    .foregroundStyle(ShroviaColors.textSecondary)

                                Text("\(series.books.count) Books · \(TimeFormat.durationShort(ms: series.totalDurationMs))\(series.totalSizeBytes > 0 ? " · \(TimeFormat.fileSize(bytes: series.totalSizeBytes))" : "")")
                                    .font(.system(size: 11, weight: .medium))
                                    .foregroundStyle(ShroviaColors.textPrimary.opacity(0.9))
                                    .tabularTime()
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 5)
                                    .liquidGlassPill()
                                    .padding(.top, 2)
                            }
                            Spacer(minLength: 0)
                        }

                        if let activeBook {
                            let ctaText = (activeResume?.positionMs ?? 0) > 0
                                ? "Resume Book #\(activeIndex + 1) (\(TimeFormat.durationShort(ms: activeRemMs)) left)"
                                : "Start Book #\(activeIndex + 1) (\(TimeFormat.durationShort(ms: activeBook.durationMs)))"

                            Button {
                                ShroviaHaptics.medium()
                                Task { await store.playBook(activeBook, resumeMs: activeResume?.positionMs) }
                            } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: "play.fill")
                                        .font(.system(size: 14))
                                    Text(ctaText)
                                        .font(.system(size: 14, weight: .semibold))
                                        .tabularTime()
                                }
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(
                                    Capsule(style: .continuous)
                                        .fill(
                                            LinearGradient(
                                                colors: [ShroviaColors.accentPrimaryLight, ShroviaColors.accentPrimary],
                                                startPoint: .leading,
                                                endPoint: .trailing
                                            )
                                        )
                                )
                                .shadow(color: ShroviaColors.accentPrimary.opacity(0.45), radius: 14, y: 4)
                            }
                            .buttonStyle(.plain)
                        }

                        HStack(spacing: 10) {
                            Button {
                                ShroviaHaptics.light()
                                store.downloads.downloadSeries(series.books)
                            } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: "arrow.down.circle")
                                        .font(.system(size: 12))
                                    Text("Download")
                                        .font(.system(size: 12, weight: .medium))
                                }
                                .foregroundStyle(ShroviaColors.textPrimary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 8)
                                .liquidGlassPill()
                            }
                            .buttonStyle(.plain)

                            Button {
                                ShroviaHaptics.light()
                                store.toggleFavoriteSeries(series.name)
                            } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: isFav ? "star.fill" : "star")
                                        .font(.system(size: 12))
                                        .foregroundStyle(isFav ? ShroviaColors.accentSecondary : ShroviaColors.accentPrimaryLight)
                                    Text("Favorite")
                                        .font(.system(size: 12, weight: .medium))
                                        .foregroundStyle(ShroviaColors.textPrimary)
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 8)
                                .liquidGlassPill()
                            }
                            .buttonStyle(.plain)

                            Button {
                                ShroviaHaptics.light()
                                withAnimation(.easeOut(duration: 0.15)) {
                                    seriesSortReversed.toggle()
                                }
                            } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: "arrow.up.arrow.down")
                                        .font(.system(size: 12))
                                    Text("Sort")
                                        .font(.system(size: 12, weight: .medium))
                                }
                                .foregroundStyle(ShroviaColors.textPrimary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 8)
                                .liquidGlassPill()
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(16)
                    .shroviaCard(cornerRadius: ShroviaRadius.card)

                    // Books Header + Filter Pill
                    HStack {
                        Text("Books (\(filteredSeriesBooks.count))")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(ShroviaColors.textPrimary)
                            .tabularTime()

                        Spacer()

                        Menu {
                            ForEach(SeriesBookFilter.allCases) { f in
                                Button {
                                    seriesFilter = f
                                } label: {
                                    HStack {
                                        Text(f.rawValue)
                                        if seriesFilter == f {
                                            Image(systemName: "checkmark")
                                        }
                                    }
                                }
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Text("Filter: \(seriesFilter.rawValue)")
                                    .font(.system(size: 12, weight: .medium))
                                Image(systemName: "chevron.down")
                                    .font(.system(size: 10, weight: .semibold))
                            }
                            .foregroundStyle(ShroviaColors.textPrimary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .liquidGlassPill()
                        }
                    }
                    .padding(.top, 4)

                    LazyVStack(spacing: 10) {
                        ForEach(filteredSeriesBooks) { book in
                            seriesBookRow(book: book, isHighlighted: book.id == activeBook?.id && (activeResume?.positionMs ?? 0) > 0)
                        }
                    }
                }
                .padding(.horizontal, ShroviaSpacing.md)
                .padding(.top, 4)
                .padding(.bottom, 175)
            }
            .refreshable {
                await store.syncLibrary(force: true)
            }
        }
    }

    private func seriesBookRow(book: BookSummary, isHighlighted: Bool) -> some View {
        let resume = store.resumes[book.id]
        let posMs = max(0, resume?.positionMs ?? 0)
        let isCompleted = book.durationMs > 0 && posMs >= Int64(Double(book.durationMs) * 0.95)
        let progress = resume?.progress ?? 0
        let posPrefix: String = {
            guard let pos = book.seriesPosition else { return "" }
            if pos.truncatingRemainder(dividingBy: 1) == 0 {
                return "#\(Int(pos)) · "
            }
            return "#\(pos) · "
        }()

        return Button {
            ShroviaHaptics.light()
            selectedBook = book
        } label: {
            VStack(spacing: 8) {
                HStack(spacing: 12) {
                    BookCoverView(book: book, size: 48, cornerRadius: 10)

                    VStack(alignment: .leading, spacing: 3) {
                        Text("\(posPrefix)\(book.title)")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(ShroviaColors.textPrimary)
                            .lineLimit(1)

                        Text("\(TimeFormat.durationShort(ms: book.durationMs)) · \(book.format.uppercased())\(book.fileSizeBytes > 0 ? " · \(TimeFormat.fileSize(bytes: book.fileSizeBytes))" : "")")
                            .font(.system(size: 11.5))
                            .foregroundStyle(ShroviaColors.textSecondary)
                            .tabularTime()
                    }

                    Spacer(minLength: 6)

                    if isCompleted {
                        HStack(spacing: 3) {
                            Image(systemName: "checkmark")
                                .font(.system(size: 10, weight: .bold))
                            Text("Completed")
                                .font(.system(size: 11, weight: .semibold))
                        }
                        .foregroundStyle(ShroviaColors.statusSuccess)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 4)
                        .liquidGlassPill()
                    } else if isHighlighted || posMs > 0 {
                        Button {
                            ShroviaHaptics.medium()
                            Task { await store.playBook(book, resumeMs: posMs) }
                        } label: {
                            Image(systemName: "play.fill")
                                .font(.system(size: 13))
                                .foregroundStyle(.white)
                                .frame(width: 34, height: 34)
                                .background(Circle().fill(ShroviaColors.accentPrimary))
                                .shadow(color: ShroviaColors.accentPrimary.opacity(0.45), radius: 8)
                        }
                        .buttonStyle(.plain)
                    } else {
                        let dlState = store.downloads.state(for: book.id)
                        switch dlState {
                        case .completed:
                            Image(systemName: "arrow.down.circle.fill")
                                .font(.system(size: 17))
                                .foregroundStyle(ShroviaColors.statusSuccess)
                                .frame(width: 34, height: 34)
                        case .inProgress(let dlProgress, _, _):
                            Button {
                                ShroviaHaptics.light()
                                store.downloads.cancelDownload(book.id)
                            } label: {
                                ZStack {
                                    Circle()
                                        .stroke(ShroviaColors.bgElevated, lineWidth: 2.5)
                                        .frame(width: 26, height: 26)
                                    Circle()
                                        .trim(from: 0, to: max(0.05, dlProgress))
                                        .stroke(ShroviaColors.accentPrimaryLight, style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
                                        .frame(width: 26, height: 26)
                                        .rotationEffect(.degrees(-90))
                                    Image(systemName: "xmark")
                                        .font(.system(size: 9, weight: .bold))
                                        .foregroundStyle(ShroviaColors.textSecondary)
                                }
                                .frame(width: 34, height: 34)
                            }
                            .buttonStyle(.plain)
                        case .idle, .failed:
                            Button {
                                ShroviaHaptics.light()
                                store.downloads.downloadBook(book)
                            } label: {
                                Image(systemName: "icloud.and.arrow.down")
                                    .font(.system(size: 15))
                                    .foregroundStyle(dlState == .idle ? ShroviaColors.textSecondary : ShroviaColors.statusError)
                                    .frame(width: 34, height: 34)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if posMs > 0 && !isCompleted {
                    HStack(spacing: 10) {
                        ProgressView(value: progress)
                            .tint(ShroviaColors.accentPrimaryLight)
                        Text("\(max(0, 100 - Int(progress * 100)))% left")
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(ShroviaColors.textSecondary)
                            .tabularTime()
                    }
                }
            }
            .padding(12)
            .shroviaCard(cornerRadius: 16, highlighted: isHighlighted)
        }
        .buttonStyle(.plain)
    }

    private func listContent(books: [BookSummary]) -> some View {
        LazyVStack(spacing: ShroviaSpacing.sm) {
            ForEach(books) { book in
                bookListRow(book: book, displayTitle: book.title)
            }
        }
        .padding(.horizontal, ShroviaSpacing.md)
        .padding(.bottom, 175)
    }

    private func bookListRow(book: BookSummary, displayTitle: String) -> some View {
        let resume = store.resumes[book.id]
        return Button {
            ShroviaHaptics.light()
            selectedBook = book
        } label: {
            HStack(spacing: ShroviaSpacing.sm) {
                BookCoverView(book: book, size: 60, cornerRadius: ShroviaRadius.md)

                VStack(alignment: .leading, spacing: 4) {
                    Text(displayTitle)
                        .font(.system(size: 15, weight: .medium, design: .serif))
                        .foregroundStyle(ShroviaColors.textPrimary)
                        .lineLimit(2)

                    Text(book.displayAuthor)
                        .font(.system(size: 12))
                        .foregroundStyle(ShroviaColors.textSecondary)
                        .lineLimit(1)

                    HStack(spacing: 8) {
                        Text(book.format.uppercased())
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(ShroviaColors.accentPrimaryLight)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Capsule().fill(ShroviaColors.accentPrimary.opacity(0.18)))

                        if book.durationMs > 0 {
                            Text(TimeFormat.durationShort(ms: book.durationMs))
                                .font(.system(size: 12))
                                .foregroundStyle(ShroviaColors.textMuted)
                                .tabularTime()
                        }

                        if let resume, resume.positionMs > 0 {
                            Text("· \(Int(resume.progress * 100))%")
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(ShroviaColors.accentSecondary)
                                .tabularTime()
                        }
                    }
                }

                Spacer(minLength: 0)

                Button {
                    ShroviaHaptics.medium()
                    Task { await store.playBook(book, resumeMs: resume?.positionMs) }
                } label: {
                    Image(systemName: "play.fill")
                        .font(.system(size: 14))
                        .foregroundStyle(ShroviaColors.onAccentPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(ShroviaColors.accentPrimary))
                }
                .buttonStyle(.plain)
            }
            .padding(ShroviaSpacing.sm)
            .shroviaCard(cornerRadius: ShroviaRadius.md)
        }
        .buttonStyle(.plain)
    }

    private func gridContent(books: [BookSummary]) -> some View {
        let columns = [GridItem(.flexible(), spacing: 14), GridItem(.flexible(), spacing: 14)]
        return LazyVGrid(columns: columns, spacing: 16) {
            ForEach(books) { book in
                standaloneGridCard(book: book)
            }
        }
        .padding(.horizontal, ShroviaSpacing.md)
        .padding(.bottom, 175)
    }
}

private struct BookDetailSheet: View {
    let book: BookSummary
    @Bindable var store: AppStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: ShroviaSpacing.lg) {
                    HStack(alignment: .top, spacing: ShroviaSpacing.md) {
                        BookCoverView(book: book, size: 112, cornerRadius: ShroviaRadius.md)

                        VStack(alignment: .leading, spacing: 6) {
                            Text(book.title)
                                .font(.system(size: 20, weight: .semibold, design: .serif))
                                .foregroundStyle(ShroviaColors.textPrimary)

                            Text(book.displayAuthor)
                                .font(.system(size: 14))
                                .foregroundStyle(ShroviaColors.textSecondary)

                            if let narrator = book.narrator {
                                Text("Narrated by \(narrator)")
                                    .font(.system(size: 12))
                                    .foregroundStyle(ShroviaColors.textMuted)
                            }

                            if book.durationMs > 0 {
                                Text(TimeFormat.durationShort(ms: book.durationMs))
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(ShroviaColors.accentPrimaryLight)
                                    .tabularTime()
                            }
                        }
                    }

                    let resume = store.resumes[book.id]
                    let dlState = store.downloads.state(for: book.id)
                    HStack(spacing: 10) {
                        Button {
                            dismiss()
                            Task { await store.playBook(book, resumeMs: resume?.positionMs) }
                        } label: {
                            HStack {
                                Image(systemName: "play.fill")
                                Text(resume != nil && (resume?.positionMs ?? 0) > 0 ? "Resume Listening" : "Start Listening")
                                    .fontWeight(.semibold)
                            }
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .background(RoundedRectangle(cornerRadius: ShroviaRadius.button).fill(ShroviaColors.accentPrimary))
                        }
                        .buttonStyle(.plain)

                        Button {
                            ShroviaHaptics.light()
                            switch dlState {
                            case .completed:
                                store.downloads.removeDownload(book.id)
                            case .inProgress:
                                store.downloads.cancelDownload(book.id)
                            case .idle, .failed:
                                store.downloads.downloadBook(book)
                            }
                        } label: {
                            Image(systemName: dlState == .completed ? "trash" : (dlState == .idle ? "arrow.down.circle" : "xmark"))
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(dlState == .completed ? ShroviaColors.statusError : ShroviaColors.textPrimary)
                                .frame(width: 50, height: 48)
                                .shroviaCard(cornerRadius: ShroviaRadius.button)
                        }
                        .buttonStyle(.plain)
                    }

                    if let desc = book.description, !desc.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Synopsis")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(ShroviaColors.textSecondary)
                            Text(desc)
                                .font(.system(size: 14))
                                .foregroundStyle(ShroviaColors.textPrimary)
                        }
                    }
                }
                .padding(ShroviaSpacing.lg)
            }
            .background(ShroviaColors.bgSurface.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
