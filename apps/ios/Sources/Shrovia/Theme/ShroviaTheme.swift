import SwiftUI
import ShroviaCore

public enum ShroviaThemePreset: String, CaseIterable, Identifiable, Sendable {
    case moonlitKingdom
    case parchmentSaga
    case botanicalSage
    case obsidian
    case oxfordLeather
    case nordicSlate
    case sunsetEmber
    case tokyoCassette
    case oledBlack

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .moonlitKingdom: return "Moonlit Kingdom"
        case .parchmentSaga: return "Parchment Saga"
        case .botanicalSage: return "Botanical Sage"
        case .obsidian: return "Obsidian"
        case .oxfordLeather: return "Oxford Leather"
        case .nordicSlate: return "Nordic Slate"
        case .sunsetEmber: return "Sunset Ember"
        case .tokyoCassette: return "Tokyo Cassette"
        case .oledBlack: return "OLED Black"
        }
    }

    public var harmonyType: String {
        switch self {
        case .moonlitKingdom: return "Split-Complementary"
        case .parchmentSaga: return "Complementary Triad"
        case .botanicalSage: return "Natural Forest Triad"
        case .obsidian: return "Studio Monolith"
        case .oxfordLeather: return "Antique Study"
        case .nordicSlate: return "Fjord & Quartz"
        case .sunsetEmber: return "Smoked Terracotta"
        case .tokyoCassette: return "Acid Cassis Triad"
        case .oledBlack: return "True Pitch Black"
        }
    }

    public var description: String {
        switch self {
        case .moonlitKingdom: return "Deep Astral Basalt + Lapis Azure + Imperial Gold"
        case .parchmentSaga: return "Warm Linen Vellum + Prussian Ink + Gilded Gold"
        case .botanicalSage: return "Deep Pine Canopy + Crushed Sage + Wild Honeycomb"
        case .obsidian: return "Basalt Mineral + Argent Steel + Living Analog Ember"
        case .oxfordLeather: return "Roasted Mahogany + Burnished Amber + Wax Crimson"
        case .nordicSlate: return "Arctic Fjord Slate + Glacial Aqua + Cobalt"
        case .sunsetEmber: return "Smoked Charcoal + Sunbaked Terracotta + Saffron"
        case .tokyoCassette: return "Nocturnal Cassis + Radiant Orchid + Electric Wasabi"
        case .oledBlack: return "Pure OLED Black + Starlight Blue + Amber"
        }
    }

    public var isLight: Bool { self == .parchmentSaga }
    public var isFunky: Bool { self == .tokyoCassette || self == .sunsetEmber }

    public var swatchColor: Color {
        switch self {
        case .moonlitKingdom: return Color(hex: 0x3E7BFA)
        case .parchmentSaga: return Color(hex: 0x17336B)
        case .botanicalSage: return Color(hex: 0x4EAA84)
        case .obsidian: return Color(hex: 0x7E95B8)
        case .oxfordLeather: return Color(hex: 0xD48B38)
        case .nordicSlate: return Color(hex: 0x2CC5B2)
        case .sunsetEmber: return Color(hex: 0xE66847)
        case .tokyoCassette: return Color(hex: 0xE056FD)
        case .oledBlack: return Color(hex: 0x6B9DFF)
        }
    }

    public var previewColors: (bg: Color, card: Color, primary: Color, secondary: Color) {
        switch self {
        case .moonlitKingdom: return (Color(hex: 0x080B18), Color(hex: 0x151D38), Color(hex: 0x3E7BFA), Color(hex: 0xE5A93C))
        case .parchmentSaga: return (Color(hex: 0xF7F2E7), Color(hex: 0xFFFFFF), Color(hex: 0x17336B), Color(hex: 0xB8801C))
        case .botanicalSage: return (Color(hex: 0x070E0A), Color(hex: 0x16251C), Color(hex: 0x4EAA84), Color(hex: 0xD89E46))
        case .obsidian: return (Color(hex: 0x0B0C10), Color(hex: 0x1A1E26), Color(hex: 0x7E95B8), Color(hex: 0xFF5F3D))
        case .oxfordLeather: return (Color(hex: 0x0F0B09), Color(hex: 0x221A14), Color(hex: 0xD48B38), Color(hex: 0xC44A32))
        case .nordicSlate: return (Color(hex: 0x081017), Color(hex: 0x162534), Color(hex: 0x2CC5B2), Color(hex: 0x1D6CBF))
        case .sunsetEmber: return (Color(hex: 0x140B0D), Color(hex: 0x29161B), Color(hex: 0xE66847), Color(hex: 0xF5A020))
        case .tokyoCassette: return (Color(hex: 0x12081C), Color(hex: 0x251438), Color(hex: 0xE056FD), Color(hex: 0xD6F836))
        case .oledBlack: return (Color(hex: 0x000000), Color(hex: 0x12141C), Color(hex: 0x6B9DFF), Color(hex: 0xE5A93C))
        }
    }
}

public enum ShroviaColors {
    public nonisolated(unsafe) static var activePreset: ShroviaThemePreset = .moonlitKingdom

    public static var bgBase: Color { activePreset.previewColors.bg }

    public static var bgSurface: Color {
        switch activePreset {
        case .moonlitKingdom: return Color(hex: 0x0E1428)
        case .parchmentSaga: return Color(hex: 0xFCF9F2)
        case .obsidian: return Color(hex: 0x13161C)
        case .oxfordLeather: return Color(hex: 0x18120E)
        case .botanicalSage: return Color(hex: 0x0E1A13)
        case .nordicSlate: return Color(hex: 0x0E1A24)
        case .sunsetEmber: return Color(hex: 0x1E1013)
        case .tokyoCassette: return Color(hex: 0x1B0E29)
        case .oledBlack: return Color(hex: 0x0A0B0F)
        }
    }

    public static var bgCard: Color { activePreset.previewColors.card }

    public static var bgCardHover: Color { Color(hex: 0x1C2649) }

    public static var bgElevated: Color {
        switch activePreset {
        case .moonlitKingdom: return Color(hex: 0x25325E)
        case .parchmentSaga: return Color(hex: 0xEDE4D2)
        case .obsidian: return Color(hex: 0x2C3444)
        case .oxfordLeather: return Color(hex: 0x392C23)
        case .botanicalSage: return Color(hex: 0x284032)
        case .nordicSlate: return Color(hex: 0x2A425B)
        case .sunsetEmber: return Color(hex: 0x45272F)
        case .tokyoCassette: return Color(hex: 0x3E215D)
        case .oledBlack: return Color(hex: 0x1D212D)
        }
    }

    public static var bgGlass: Color { Color(hex: 0x101732, opacity: 0.85) }

    public static var accentPrimary: Color { activePreset.previewColors.primary }

    public static var accentPrimaryLight: Color {
        switch activePreset {
        case .moonlitKingdom: return Color(hex: 0x6B9DFF)
        case .parchmentSaga: return Color(hex: 0x2D4E96)
        case .obsidian: return Color(hex: 0x9EB2D2)
        case .oxfordLeather: return Color(hex: 0xE5A65E)
        case .botanicalSage: return Color(hex: 0x75C7A5)
        case .nordicSlate: return Color(hex: 0x63DFC0)
        case .sunsetEmber: return Color(hex: 0xF0876B)
        case .tokyoCassette: return Color(hex: 0xEAA6FD)
        case .oledBlack: return Color(hex: 0x8FB4FF)
        }
    }

    public static let onAccentPrimary = Color.white

    public static var accentSecondary: Color { activePreset.previewColors.secondary }

    public static let onAccentSecondary = Color(hex: 0x080B18)
    public static let accentHero = Color(hex: 0xA07CF8)
    public static var ember: Color { accentSecondary }

    public static var textPrimary: Color {
        activePreset.isLight ? Color(hex: 0x1B1510) : Color(hex: 0xEEF2FF)
    }
    public static var textSecondary: Color {
        activePreset.isLight ? Color(hex: 0x524436) : Color(hex: 0xA7B5DC)
    }
    public static var textMuted: Color {
        activePreset.isLight ? Color(hex: 0x726051) : Color(hex: 0x7584B0)
    }
    public static let textDisabled = Color(hex: 0x454B57)

    public static let statusSuccess = Color(hex: 0x4EAE87)
    public static let statusWarning = Color(hex: 0xE5A93C)
    public static let statusError = Color(hex: 0xD95D5D)

    public static let borderSubtle = Color(hex: 0x8B9EE6, opacity: 0.14)
    public static var borderFocused: Color { accentPrimary.opacity(0.45) }
    public static var ambientGlow: Color { bgCard }
}

public enum ShroviaSpacing {
    public static let xxxs: CGFloat = 2
    public static let xxs: CGFloat = 4
    public static let xs: CGFloat = 8
    public static let sm: CGFloat = 12
    public static let md: CGFloat = 16
    public static let lg: CGFloat = 24
    public static let xl: CGFloat = 32
    public static let xxl: CGFloat = 48
}

public enum ShroviaRadius {
    public static let sm: CGFloat = 8
    public static let md: CGFloat = 12
    public static let button: CGFloat = 18
    public static let miniPlayer: CGFloat = 16
    public static let card: CGFloat = 22
    public static let sheet: CGFloat = 28
}

extension Color {
    init(hex: UInt32, opacity: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: opacity)
    }
}

public struct SpecularRimBorder: ViewModifier {
    var cornerRadius: CGFloat = ShroviaRadius.card

    public func body(content: Content) -> some View {
        content
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(
                        LinearGradient(
                            stops: [
                                .init(color: .white.opacity(0.42), location: 0.00),
                                .init(color: .white.opacity(0.14), location: 0.25),
                                .init(color: .white.opacity(0.04), location: 0.80),
                                .init(color: .white.opacity(0.12), location: 1.00),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        ),
                        lineWidth: 1
                    )
            )
    }
}

public struct ShroviaCardModifier: ViewModifier {
    var cornerRadius: CGFloat = ShroviaRadius.card
    var highlighted: Bool = false

    public func body(content: Content) -> some View {
        content
            .background(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .fill(.ultraThinMaterial)
                    .overlay(
                        RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                            .fill(ShroviaColors.bgCard.opacity(highlighted ? 0.72 : 0.62))
                    )
            )
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(
                        LinearGradient(
                            stops: [
                                .init(
                                    color: highlighted
                                        ? ShroviaColors.accentPrimaryLight.opacity(0.85)
                                        : Color.white.opacity(0.36),
                                    location: 0.0
                                ),
                                .init(
                                    color: highlighted
                                        ? ShroviaColors.accentPrimary.opacity(0.40)
                                        : Color.white.opacity(0.10),
                                    location: 0.5
                                ),
                                .init(
                                    color: highlighted
                                        ? ShroviaColors.accentPrimaryLight.opacity(0.55)
                                        : Color.white.opacity(0.05),
                                    location: 1.0
                                ),
                            ],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        ),
                        lineWidth: highlighted ? 1.5 : 1.0
                    )
            )
            .shadow(
                color: highlighted ? ShroviaColors.accentPrimary.opacity(0.28) : .black.opacity(0.30),
                radius: highlighted ? 14 : 10,
                y: 4
            )
    }
}

public struct LiquidGlassPillModifier: ViewModifier {
    public func body(content: Content) -> some View {
        content
            .background(
                Capsule(style: .continuous)
                    .fill(.ultraThinMaterial)
                    .overlay(
                        Capsule(style: .continuous)
                            .fill(ShroviaColors.bgCard.opacity(0.55))
                    )
            )
            .overlay(
                Capsule(style: .continuous)
                    .strokeBorder(
                        LinearGradient(
                            colors: [Color.white.opacity(0.38), Color.white.opacity(0.08)],
                            startPoint: .top,
                            endPoint: .bottom
                        ),
                        lineWidth: 1
                    )
            )
    }
}

extension View {
    public func shroviaCard(cornerRadius: CGFloat = ShroviaRadius.card, highlighted: Bool = false) -> some View {
        modifier(ShroviaCardModifier(cornerRadius: cornerRadius, highlighted: highlighted))
    }

    public func liquidGlassPill() -> some View {
        modifier(LiquidGlassPillModifier())
    }

    public func specularRim(cornerRadius: CGFloat = ShroviaRadius.card) -> some View {
        modifier(SpecularRimBorder(cornerRadius: cornerRadius))
    }

    public func tabularTime() -> some View {
        monospacedDigit()
    }
}

public struct BookCoverView: View {
    public let book: BookSummary
    public let size: CGFloat?
    public let cornerRadius: CGFloat
    public var onAccentExtracted: ((Color) -> Void)?

    @State private var loadedImage: UIImage?

    public init(
        book: BookSummary,
        size: CGFloat? = 64,
        cornerRadius: CGFloat = ShroviaRadius.md,
        onAccentExtracted: ((Color) -> Void)? = nil
    ) {
        self.book = book
        self.size = size
        self.cornerRadius = cornerRadius
        self.onAccentExtracted = onAccentExtracted
    }

    public var body: some View {
        Color.clear
            .modifier(OptionalSquareFrame(size: size))
            .overlay {
                if let loadedImage {
                    Image(uiImage: loadedImage)
                        .resizable()
                        .scaledToFill()
                } else {
                    fallbackCover
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(Color.white.opacity(0.10), lineWidth: 1)
            )
            .task(id: book.coverUrl) {
                guard let cover = book.coverUrl else {
                    loadedImage = nil
                    return
                }
                if let result = await CoverImageStore.shared.image(for: cover) {
                    loadedImage = result.image
                    onAccentExtracted?(result.accent)
                }
            }
    }

    private var fallbackCover: some View {
        ZStack {
            LinearGradient(
                colors: [ShroviaColors.bgElevated, ShroviaColors.accentPrimary.opacity(0.45)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            Text(book.monogram)
                .font(.system(size: max(14, (size ?? 120) * 0.28), weight: .semibold, design: .serif))
                .foregroundStyle(ShroviaColors.textPrimary.opacity(0.9))
        }
    }
}

private struct OptionalSquareFrame: ViewModifier {
    let size: CGFloat?

    func body(content: Content) -> some View {
        if let size {
            content.frame(width: size, height: size)
        } else {
            content.aspectRatio(1, contentMode: .fit)
        }
    }
}
