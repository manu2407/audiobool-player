import Flutter
import UIKit
import UniformTypeIdentifiers

/// iOS side of the `audiobool/storage` method channel: native folder
/// picking with security-scoped bookmarks, mirroring the Android channel
/// in MainActivity.kt. The document picker is the only way an iOS app can
/// reach user audiobooks outside its sandbox.
final class StorageChannel: NSObject, UIDocumentPickerDelegate {
    static let pluginName = "AudioboolStorageChannel"
    static let bookmarkFileName = "audiobool-folder.bookmark"
    private static let channelName = "audiobool/storage"

    private let channel: FlutterMethodChannel
    private var pickerCompletion: FlutterResult?

    init(messenger: FlutterBinaryMessenger) {
        channel = FlutterMethodChannel(
            name: StorageChannel.channelName,
            binaryMessenger: messenger
        )
        super.init()
        channel.setMethodCallHandler(handle)
    }

    private func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
        switch call.method {
        case "pickFolder":
            pickFolder(result: result)
        case "restoreFolderAccess":
            result(restoreFolderAccess())
        default:
            result(FlutterMethodNotImplemented)
        }
    }

    /// Presents the system document picker for a single folder and resolves
    /// [result] with the folder path (or null when cancelled).
    private func pickFolder(result: @escaping FlutterResult) {
        guard pickerCompletion == nil else {
            result(FlutterError(
                code: "picker_busy",
                message: "A folder picker is already open",
                details: nil
            ))
            return
        }
        pickerCompletion = result

        let picker: UIDocumentPickerViewController
        if #available(iOS 14.0, *) {
            picker = UIDocumentPickerViewController(forOpeningContentTypes: [.folder])
        } else {
            picker = UIDocumentPickerViewController(
                documentTypes: ["public.folder"],
                in: .open
            )
        }
        picker.delegate = self
        picker.allowsMultipleSelection = false

        guard let presenter = topViewController() else {
            finishPick(nil)
            return
        }
        presenter.present(picker, animated: true)
    }

    // MARK: - UIDocumentPickerDelegate

    func documentPicker(
        _ controller: UIDocumentPickerViewController,
        didPickDocumentsAt urls: [URL]
    ) {
        guard let url = urls.first else {
            finishPick(nil)
            return
        }
        // Security-scoped access is process-wide once started, so the Rust
        // scanner and just_audio can read the picked files for this session.
        _ = url.startAccessingSecurityScopedResource()
        persistBookmark(for: url)
        finishPick(url.path)
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        finishPick(nil)
    }

    private func finishPick(_ path: String?) {
        pickerCompletion?(path)
        pickerCompletion = nil
    }

    // MARK: - Security-scoped bookmarks

    /// Re-grants access to the folder picked in a previous session so paths
    /// stored in the SQLite library stay readable after an app restart.
    /// Returns the folder path, or null when no bookmark exists.
    private func restoreFolderAccess() -> String? {
        guard let bookmark = readBookmark() else { return nil }
        var isStale = false
        guard let url = try? URL(
            resolvingBookmarkData: bookmark,
            options: .withSecurityScope,
            relativeTo: nil,
            bookmarkDataIsStale: &isStale
        ) else {
            return nil
        }
        _ = url.startAccessingSecurityScopedResource()
        return url.path
    }

    private func persistBookmark(for url: URL) {
        guard let data = try? url.bookmarkData(
            options: .withSecurityScope,
            includingResourceValuesForKeys: nil,
            relativeTo: nil
        ) else {
            return
        }
        try? data.write(to: bookmarkURL())
    }

    private func readBookmark() -> Data? {
        try? Data(contentsOf: bookmarkURL())
    }

    private func bookmarkURL() -> URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)
            .first!
            .appendingPathComponent(StorageChannel.bookmarkFileName)
    }

    // MARK: - Presentation helpers

    private func topViewController() -> UIViewController? {
        guard let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive })
            ?? UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first
        else {
            return nil
        }
        var top = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController
            ?? scene.windows.first?.rootViewController
        while let presented = top?.presentedViewController {
            top = presented
        }
        return top
    }
}
