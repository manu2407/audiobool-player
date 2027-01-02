import SwiftUI
import ShroviaCore

@main
public struct ShroviaApp: App {
    @State private var store = AppStore()

    public init() {}

    public var body: some Scene {
        WindowGroup {
            RootView(store: store)
                .preferredColorScheme(.dark)
                .tint(ShroviaColors.accentPrimary)
        }
    }
}

public struct RootView: View {
    @Bindable var store: AppStore

    public init(store: AppStore) {
        self.store = store
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            Group {
                switch store.selectedTab {
                case .home:
                    HomeView(store: store)
                case .library:
                    LibraryView(store: store)
                case .player:
                    PlayerView(store: store)
                case .settings:
                    SettingsView(store: store)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            VStack(spacing: 10) {
                if let book = store.audio.currentBook, store.selectedTab != .player {
                    MiniPlayerBar(book: book, audio: store.audio) {
                        withAnimation(.easeOut(duration: 0.2)) {
                            store.selectedTab = .player
                        }
                    }
                    .padding(.horizontal, ShroviaSpacing.md)
                }

                FloatingDockNav(selectedTab: $store.selectedTab)
                    .padding(.horizontal, ShroviaSpacing.md)
            }
            .padding(.bottom, 8)
        }
        .background(ShroviaColors.bgBase.ignoresSafeArea())
        .task {
            if store.books.isEmpty {
                await store.syncLibrary()
            }
        }
    }
}
