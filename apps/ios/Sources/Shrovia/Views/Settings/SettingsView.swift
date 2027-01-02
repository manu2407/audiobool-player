import SwiftUI
import ShroviaCore

public struct SettingsView: View {
    @Bindable var store: AppStore

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Settings")
                        .font(.system(size: 32, weight: .bold, design: .serif))
                        .foregroundStyle(ShroviaColors.textPrimary)
                        .padding(.bottom, 4)

                    // 1. Kestrel Server
                    NavigationLink {
                        KestrelServerSettingsView(store: store)
                    } label: {
                        hubRow(
                            icon: "server.rack",
                            iconColor: ShroviaColors.accentPrimary,
                            title: "Kestrel Server",
                            subtitle: kestrelSubtitle
                        )
                    }
                    .buttonStyle(.plain)

                    // 2. Appearance
                    NavigationLink {
                        AppearanceSettingsView(store: store)
                    } label: {
                        hubRow(
                            icon: "paintpalette.fill",
                            iconColor: ShroviaColors.accentHero,
                            title: "Appearance",
                            subtitle: "\(store.themePreset.displayName) · Liquid Glass"
                        )
                    }
                    .buttonStyle(.plain)

                    // 3. Playback
                    NavigationLink {
                        PlaybackSettingsView(store: store)
                    } label: {
                        hubRow(
                            icon: "play.circle.fill",
                            iconColor: ShroviaColors.accentSecondary,
                            title: "Playback",
                            subtitle: "-\(store.skipBackwardSec)s / +\(store.skipForwardSec)s · Smart rewind \(store.smartRewindEnabled ? "On" : "Off")"
                        )
                    }
                    .buttonStyle(.plain)

                    // 4. Library & Storage
                    NavigationLink {
                        LibraryStorageSettingsView(store: store)
                    } label: {
                        hubRow(
                            icon: "internaldrive.fill",
                            iconColor: ShroviaColors.statusSuccess,
                            title: "Library & Storage",
                            subtitle: "\(store.books.count) books · \(TimeFormat.fileSize(bytes: store.downloads.totalDownloadedBytes())) offline"
                        )
                    }
                    .buttonStyle(.plain)

                    // 5. About & Privacy
                    NavigationLink {
                        AboutPrivacySettingsView(store: store)
                    } label: {
                        hubRow(
                            icon: "info.circle.fill",
                            iconColor: ShroviaColors.accentPrimaryLight,
                            title: "About & Privacy",
                            subtitle: "Shrovia iOS · Zero telemetry"
                        )
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, ShroviaSpacing.md)
                .padding(.top, ShroviaSpacing.sm)
                .padding(.bottom, 180)
            }
            .background(ShroviaColors.bgBase.ignoresSafeArea())
            .navigationBarHidden(true)
        }
    }

    private var kestrelSubtitle: String {
        let host = store.kestrelEndpoint
            .replacingOccurrences(of: "http://", with: "")
            .replacingOccurrences(of: "https://", with: "")
        switch store.connectionStatus {
        case .connected(_, let count, let rtt):
            return "Online · \(count) books (\(rtt)ms)"
        case .authRequired:
            return "Auth required (401)"
        case .error:
            return "Offline · \(host)"
        default:
            return host.isEmpty ? "Connect your self-hosted server" : host
        }
    }

    private func hubRow(icon: String, iconColor: Color, title: String, subtitle: String) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(iconColor)
                .frame(width: 42, height: 42)
                .background(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(iconColor.opacity(0.16))
                )

            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(ShroviaColors.textPrimary)
                Text(subtitle)
                    .font(.system(size: 12.5))
                    .foregroundStyle(ShroviaColors.textSecondary)
                    .lineLimit(1)
            }

            Spacer(minLength: 4)

            Image(systemName: "chevron.right")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(ShroviaColors.textMuted)
        }
        .padding(14)
        .shroviaCard(cornerRadius: 18)
    }
}

private struct KestrelServerSettingsView: View {
    @Bindable var store: AppStore

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 12) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Endpoint URL")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(ShroviaColors.textSecondary)
                        TextField("http://...", text: $store.kestrelEndpoint)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .keyboardType(.URL)
                            .foregroundStyle(ShroviaColors.textPrimary)
                            .padding(12)
                            .background(RoundedRectangle(cornerRadius: ShroviaRadius.md).fill(ShroviaColors.bgSurface))
                            .overlay(RoundedRectangle(cornerRadius: ShroviaRadius.md).strokeBorder(ShroviaColors.borderSubtle, lineWidth: 1))
                    }

                    VStack(alignment: .leading, spacing: 4) {
                        Text("Bearer Token (optional)")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(ShroviaColors.textSecondary)
                        SecureField("Token", text: $store.kestrelToken)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .foregroundStyle(ShroviaColors.textPrimary)
                            .padding(12)
                            .background(RoundedRectangle(cornerRadius: ShroviaRadius.md).fill(ShroviaColors.bgSurface))
                            .overlay(RoundedRectangle(cornerRadius: ShroviaRadius.md).strokeBorder(ShroviaColors.borderSubtle, lineWidth: 1))
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            presetChip(label: "Local VM", url: KestrelDefaults.vmEndpoint)
                            presetChip(label: "Loopback", url: KestrelDefaults.loopbackEndpoint)
                            presetChip(label: "Tailscale", url: KestrelDefaults.defaultEndpoint)
                            presetChip(label: "Tailscale IP", url: KestrelDefaults.fallbackTailscaleEndpoint)
                            presetChip(label: "LAN mDNS", url: KestrelDefaults.lanMdnsEndpoint)
                        }
                    }

                    Button {
                        ShroviaHaptics.light()
                        Task { await store.testAndSyncKestrel() }
                    } label: {
                        HStack {
                            Image(systemName: "arrow.triangle.2.circlepath")
                            Text("Test Connection & Sync")
                                .fontWeight(.semibold)
                            Spacer()
                            if store.isSyncing {
                                ProgressView().tint(.white)
                            }
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .background(RoundedRectangle(cornerRadius: ShroviaRadius.md).fill(ShroviaColors.accentPrimary))
                    }
                    .buttonStyle(.plain)

                    Button {
                        ShroviaHaptics.light()
                        Task {
                            if let best = await store.client.resolveBestEndpoint(preferred: store.kestrelEndpoint) {
                                store.kestrelEndpoint = best
                                await store.testAndSyncKestrel()
                            }
                        }
                    } label: {
                        HStack {
                            Image(systemName: "dot.radiowaves.left.and.right")
                            Text("Auto-Find Best Route")
                                .fontWeight(.medium)
                            Spacer()
                        }
                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .liquidGlassPill()
                    }
                    .buttonStyle(.plain)

                    connectionStatusRow
                }
                .padding(ShroviaSpacing.md)
                .shroviaCard()
            }
            .padding(ShroviaSpacing.md)
            .padding(.bottom, 160)
        }
        .background(ShroviaColors.bgBase.ignoresSafeArea())
        .navigationTitle("Kestrel Server")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func presetChip(label: String, url: String) -> some View {
        let isActive = KestrelURLBuilder.cleanEndpoint(store.kestrelEndpoint) == url
        return Button {
            ShroviaHaptics.light()
            store.kestrelEndpoint = url
        } label: {
            Text(label)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(isActive ? .white : ShroviaColors.accentPrimaryLight)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(
                    Capsule().fill(isActive ? ShroviaColors.accentPrimary.opacity(0.55) : ShroviaColors.bgElevated)
                )
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private var connectionStatusRow: some View {
        switch store.connectionStatus {
        case .idle:
            EmptyView()
        case .checking:
            HStack(spacing: 8) {
                ProgressView()
                Text("Checking server…")
                    .font(.system(size: 13))
                    .foregroundStyle(ShroviaColors.textSecondary)
            }
            .padding(.top, 4)
        case .connected(let engine, let count, let rttMs):
            Label("Online · \(engine) · \(count) books (\(rttMs)ms)", systemImage: "checkmark.circle.fill")
                .font(.system(size: 13))
                .foregroundStyle(ShroviaColors.statusSuccess)
                .padding(.top, 4)
        case .authRequired:
            Label("Authentication required (401) — enter Bearer token", systemImage: "lock.fill")
                .font(.system(size: 13))
                .foregroundStyle(ShroviaColors.statusWarning)
                .padding(.top, 4)
        case .error(let msg):
            Label(msg, systemImage: "exclamationmark.triangle.fill")
                .font(.system(size: 13))
                .foregroundStyle(ShroviaColors.statusError)
                .padding(.top, 4)
        }
    }
}

private struct AppearanceSettingsView: View {
    @Bindable var store: AppStore
    @State private var selectedCategory = "All"

    private let categories = ["All", "Dark", "Light", "OLED", "Funky"]

    private var filteredPresets: [ShroviaThemePreset] {
        switch selectedCategory {
        case "Dark": return ShroviaThemePreset.allCases.filter { !$0.isLight && $0 != .oledBlack }
        case "Light": return ShroviaThemePreset.allCases.filter { $0.isLight }
        case "OLED": return ShroviaThemePreset.allCases.filter { $0 == .oledBlack }
        case "Funky": return ShroviaThemePreset.allCases.filter { $0.isFunky }
        default: return ShroviaThemePreset.allCases
        }
    }

    var body: some View {
        let columns = [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)]
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Theme")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(ShroviaColors.textPrimary)
                            Text("Choose your preferred aesthetic")
                                .font(.system(size: 12))
                                .foregroundStyle(ShroviaColors.textMuted)
                        }
                        Spacer()
                        Text(store.themePreset.displayName)
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(Capsule().fill(ShroviaColors.accentPrimary))
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(categories, id: \.self) { cat in
                                let active = selectedCategory == cat
                                Button {
                                    ShroviaHaptics.light()
                                    selectedCategory = cat
                                } label: {
                                    Text(cat)
                                        .font(.system(size: 12, weight: active ? .bold : .medium))
                                        .foregroundStyle(active ? .white : ShroviaColors.textSecondary)
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 6)
                                        .background(Capsule().fill(active ? ShroviaColors.accentPrimary : ShroviaColors.bgElevated))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }

                    LazyVGrid(columns: columns, spacing: 12) {
                        ForEach(filteredPresets) { preset in
                            let active = store.themePreset == preset
                            let p = preset.previewColors
                            Button {
                                ShroviaHaptics.light()
                                store.themePreset = preset
                            } label: {
                                VStack(alignment: .leading, spacing: 10) {
                                    // Mini theme preview card
                                    HStack(spacing: 6) {
                                        RoundedRectangle(cornerRadius: 6)
                                            .fill(p.card)
                                            .frame(width: 34, height: 22)
                                            .overlay(
                                                RoundedRectangle(cornerRadius: 6)
                                                    .strokeBorder(Color.white.opacity(0.18), lineWidth: 1)
                                            )
                                        Circle().fill(p.primary).frame(width: 12, height: 12)
                                        Circle().fill(p.secondary).frame(width: 12, height: 12)
                                        Spacer()
                                        if active {
                                            Image(systemName: "checkmark.circle.fill")
                                                .font(.system(size: 14))
                                                .foregroundStyle(ShroviaColors.accentPrimaryLight)
                                        }
                                    }
                                    .padding(8)
                                    .background(RoundedRectangle(cornerRadius: 10).fill(p.bg))

                                    Text(preset.displayName)
                                        .font(.system(size: 13.5, weight: active ? .bold : .semibold))
                                        .foregroundStyle(ShroviaColors.textPrimary)
                                        .lineLimit(1)
                                }
                                .padding(10)
                                .shroviaCard(cornerRadius: 16, highlighted: active)
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    Text("\(store.themePreset.harmonyType) · \(store.themePreset.description)")
                        .font(.system(size: 12))
                        .foregroundStyle(ShroviaColors.textMuted)
                }
                .padding(ShroviaSpacing.md)
                .shroviaCard()
            }
            .padding(ShroviaSpacing.md)
            .padding(.bottom, 160)
        }
        .background(ShroviaColors.bgBase.ignoresSafeArea())
        .navigationTitle("Appearance")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct PlaybackSettingsView: View {
    @Bindable var store: AppStore

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                HStack {
                    Text("Skip Backward")
                        .foregroundStyle(ShroviaColors.textPrimary)
                    Spacer()
                    Picker("Skip Backward", selection: $store.skipBackwardSec) {
                        Text("10s").tag(10)
                        Text("15s").tag(15)
                        Text("30s").tag(30)
                    }
                    .tint(ShroviaColors.accentPrimaryLight)
                }
                .padding(ShroviaSpacing.md)

                Divider().overlay(ShroviaColors.borderSubtle)

                HStack {
                    Text("Skip Forward")
                        .foregroundStyle(ShroviaColors.textPrimary)
                    Spacer()
                    Picker("Skip Forward", selection: $store.skipForwardSec) {
                        Text("15s").tag(15)
                        Text("30s").tag(30)
                        Text("45s").tag(45)
                        Text("60s").tag(60)
                    }
                    .tint(ShroviaColors.accentPrimaryLight)
                }
                .padding(ShroviaSpacing.md)

                Divider().overlay(ShroviaColors.borderSubtle)

                Toggle("Smart Rewind on Pause", isOn: $store.smartRewindEnabled)
                    .foregroundStyle(ShroviaColors.textPrimary)
                    .tint(ShroviaColors.accentPrimary)
                    .padding(ShroviaSpacing.md)
            }
            .shroviaCard()
            .padding(ShroviaSpacing.md)
            .padding(.bottom, 160)
        }
        .background(ShroviaColors.bgBase.ignoresSafeArea())
        .navigationTitle("Playback")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct LibraryStorageSettingsView: View {
    @Bindable var store: AppStore

    var body: some View {
        let downloadedBooks = store.books.filter { store.downloads.isBookDownloaded($0.id) }
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text("Offline Downloads")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(ShroviaColors.textSecondary)
                    Spacer()
                    Text(TimeFormat.fileSize(bytes: store.downloads.totalDownloadedBytes()))
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(ShroviaColors.accentPrimaryLight)
                        .tabularTime()
                }

                VStack(spacing: 0) {
                    if downloadedBooks.isEmpty {
                        Text("No downloaded books yet. Download books from Series Detail or Book Details.")
                            .font(.system(size: 13))
                            .foregroundStyle(ShroviaColors.textSecondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(ShroviaSpacing.md)
                    } else {
                        ForEach(Array(downloadedBooks.enumerated()), id: \.element.id) { idx, book in
                            if idx > 0 {
                                Divider().overlay(ShroviaColors.borderSubtle)
                            }
                            HStack(spacing: 10) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(book.title)
                                        .font(.system(size: 14, weight: .medium))
                                        .foregroundStyle(ShroviaColors.textPrimary)
                                        .lineLimit(1)
                                    Text(TimeFormat.fileSize(bytes: book.fileSizeBytes))
                                        .font(.system(size: 12))
                                        .foregroundStyle(ShroviaColors.textMuted)
                                        .tabularTime()
                                }
                                Spacer()
                                Button {
                                    ShroviaHaptics.light()
                                    store.downloads.removeDownload(book.id)
                                } label: {
                                    Image(systemName: "trash")
                                        .font(.system(size: 14))
                                        .foregroundStyle(ShroviaColors.statusError)
                                        .frame(width: 32, height: 32)
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(ShroviaSpacing.md)
                        }
                    }
                }
                .shroviaCard()
            }
            .padding(ShroviaSpacing.md)
            .padding(.bottom, 160)
        }
        .background(ShroviaColors.bgBase.ignoresSafeArea())
        .navigationTitle("Library & Storage")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct AboutPrivacySettingsView: View {
    @Bindable var store: AppStore

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                VStack(spacing: 0) {
                    infoRow(label: "App", value: "Shrovia iOS")
                    Divider().overlay(ShroviaColors.borderSubtle)
                    infoRow(label: "Audio Engine", value: "AVFoundation + Kestrel 30m")
                    Divider().overlay(ShroviaColors.borderSubtle)
                    infoRow(label: "Theme", value: store.themePreset.displayName)
                    if let msg = store.syncMessage {
                        Divider().overlay(ShroviaColors.borderSubtle)
                        infoRow(label: "Last Sync", value: msg)
                    }
                }
                .shroviaCard()

                VStack(alignment: .leading, spacing: 6) {
                    Text("Privacy")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(ShroviaColors.textPrimary)
                    Text("No accounts, no telemetry. Your library, playback positions, and bookmarks stay on your device and your Kestrel server.")
                        .font(.system(size: 13))
                        .foregroundStyle(ShroviaColors.textSecondary)
                }
                .padding(ShroviaSpacing.md)
                .frame(maxWidth: .infinity, alignment: .leading)
                .shroviaCard()
            }
            .padding(ShroviaSpacing.md)
            .padding(.bottom, 160)
        }
        .background(ShroviaColors.bgBase.ignoresSafeArea())
        .navigationTitle("About & Privacy")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func infoRow(label: String, value: String) -> some View {
        HStack {
            Text(label)
                .foregroundStyle(ShroviaColors.textSecondary)
            Spacer()
            Text(value)
                .foregroundStyle(ShroviaColors.textPrimary)
                .multilineTextAlignment(.trailing)
        }
        .font(.system(size: 14))
        .padding(ShroviaSpacing.md)
    }
}
