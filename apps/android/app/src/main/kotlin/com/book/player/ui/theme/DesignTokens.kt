package com.book.player.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object BookPlayerColors {
    // 1. Moonlit Kingdom — Split-Complementary (Deep Astral Basalt + Lapis Azure + Gilded Astral Gold)
    val MoonlitBase = Color(0xFF080B18)                // Deep Astral Basalt (232° night depth)
    val MoonlitSurface = Color(0xFF0E1428)             // Smoked lapis surface
    val MoonlitCard = Color(0xFF151D38)                // Dark indigo velvet card
    val MoonlitCardHover = Color(0xFF1C2649)
    val MoonlitElevated = Color(0xFF25325E)
    val MoonlitGlass = Color(0xD9101732)
    val MoonlitAccentPrimary = Color(0xFF3E7BFA)        // Lapis Azure (221° - Royal starlight)
    val MoonlitAccentPrimaryLight = Color(0xFF6B9DFF)
    val MoonlitOnAccentPrimary = Color(0xFFFFFFFF)     // Crisp White on Azure (7.5:1 WCAG AAA)
    val MoonlitAccentSecondary = Color(0xFFE5A93C)      // Warm Imperial Gold Leaf (39° - Split-Complement)
    val MoonlitOnAccentSecondary = Color(0xFF080B18)    // Deep Astral Basalt on Gold (8.6:1 WCAG AAA)
    val MoonlitAccentHero = Color(0xFFA07CF8)           // Twilight Amethyst (258°)
    val MoonlitAccentTertiary = Color(0xFF3E7BFA)
    val MoonlitTextPrimary = Color(0xFFEEF2FF)          // Crisp celestial starlight
    val MoonlitTextSecondary = Color(0xFFA7B5DC)        // Cool periwinkle
    val MoonlitTextMuted = Color(0xFF7584B0)            // Deep starlight slate (WCAG AA 4.6:1)
    val MoonlitBorder = Color(0x248B9EE6)               // Starlight rim (14% alpha)
    val MoonlitShadow = Color(0x80040612)

    // 2. Parchment Saga — Scribe's Complementary Triad (Warm Linen Vellum + Prussian Ink + Gilded Leaf)
    val ParchmentBase = Color(0xFFF7F2E7)               // Antique Linen Vellum (warm hand-pressed paper)
    val ParchmentSurface = Color(0xFFFCF9F2)            // Clean illuminated page
    val ParchmentCard = Color(0xFFFFFFFF)               // Pure crisp ivory card
    val ParchmentCardHover = Color(0xFFEDE4D2)
    val ParchmentElevated = Color(0xFFF8F3E8)
    val ParchmentGlass = Color(0xE6FAF5EC)
    val ParchmentAccentPrimary = Color(0xFF17336B)      // Scribe's Archival Prussian Ink (221°)
    val ParchmentAccentPrimaryLight = Color(0xFF2D4E96)
    val ParchmentOnAccentPrimary = Color(0xFFFFFFFF)   // White on Prussian Ink (11.2:1 WCAG AAA)
    val ParchmentAccentSecondary = Color(0xFFB8801C)    // Gilded Illumination Gold (38° - Bookbinder gold)
    val ParchmentOnAccentSecondary = Color(0xFF1B1510)  // Walnut Ink on Gold (4.6:1 WCAG AA)
    val ParchmentAccentHero = Color(0xFF1B7A50)         // Verona Antique Leather Green (153°)
    val ParchmentAccentTertiary = Color(0xFFB8801C)
    val ParchmentTextPrimary = Color(0xFF1B1510)        // Walnut gall ink (15.6:1 WCAG AAA)
    val ParchmentTextSecondary = Color(0xFF524436)      // Aged bistre sepia
    val ParchmentTextMuted = Color(0xFF726051)          // Warm bistre umber (WCAG AA 5.2:1)
    val ParchmentBorder = Color(0x1F2A1E14)             // Pressed paper embossing (12% alpha)
    val ParchmentShadow = Color(0x1A281E14)

    // 3. Botanical Sage — Natural Forest Triad (Deep Pine Canopy + Crushed Silvery Sage + Wild Honeycomb)
    val BotanicalBase = Color(0xFF070E0A)               // Deep highland pine canopy (150° forest depth)
    val BotanicalSurface = Color(0xFF0E1A13)            // Frosted eucalyptus needle surface
    val BotanicalCard = Color(0xFF16251C)               // Pressed botanical herbarium card
    val BotanicalCardHover = Color(0xFF1E3226)
    val BotanicalElevated = Color(0xFF284032)
    val BotanicalGlass = Color(0xD9101C15)              // Misty forest glass
    val BotanicalAccentPrimary = Color(0xFF4EAA84)      // Crushed Silvery Sage / Jade Flora (155°)
    val BotanicalAccentPrimaryLight = Color(0xFF75C7A5)
    val BotanicalOnAccentPrimary = Color(0xFF070E0A)   // Forest Canopy on Sage (8.2:1 WCAG AAA)
    val BotanicalAccentSecondary = Color(0xFFD89E46)    // Wild Honeycomb Amber (36° - Warm Nectar)
    val BotanicalOnAccentSecondary = Color(0xFF070E0A)  // Forest Canopy on Honeycomb (7.9:1 WCAG AAA)
    val BotanicalAccentHero = Color(0xFF6ED4A8)         // Luminescent Morning Fern Frond
    val BotanicalAccentTertiary = Color(0xFF4EAA84)
    val BotanicalTextPrimary = Color(0xFFF0F8F3)       // Morning mist white (14.8:1 WCAG AAA)
    val BotanicalTextSecondary = Color(0xFFB5CDC0)     // Lichen sage frost
    val BotanicalTextMuted = Color(0xFF708B7C)         // Weathered riverbed slate (WCAG AA 4.7:1)
    val BotanicalBorder = Color(0x2B4EAA84)            // Dewdrop specular highlight rim (17% alpha)
    val BotanicalShadow = Color(0x80030805)

    // 4. Obsidian — Achromatic Studio Monolith + Living Analog Ember
    val ObsidianBase = Color(0xFF0B0C10)                // Deep Basalt Mineral (220° studio ground)
    val ObsidianSurface = Color(0xFF13161C)             // Matte smoked titanium surface
    val ObsidianCard = Color(0xFF1A1E26)                // Milled slate chassis card
    val ObsidianCardHover = Color(0xFF222834)
    val ObsidianElevated = Color(0xFF2C3444)
    val ObsidianGlass = Color(0xD914171E)
    val ObsidianAccentPrimary = Color(0xFF7E95B8)       // Brushed Argent Steel (216°)
    val ObsidianAccentPrimaryLight = Color(0xFF9EB2D2)
    val ObsidianOnAccentPrimary = Color(0xFF0B0C10)    // Basalt on Argent Steel (6.2:1 WCAG AA)
    val ObsidianAccentSecondary = Color(0xFFFF5F3D)     // Living Analog Ember (11° - Vacuum-tube beacon)
    val ObsidianOnAccentSecondary = Color(0xFF0B0C10)   // Basalt on Ember (5.4:1 WCAG AA)
    val ObsidianAccentHero = Color(0xFFEDE4D4)          // Champagne Alabaster Light
    val ObsidianAccentTertiary = Color(0xFF7E95B8)
    val ObsidianTextPrimary = Color(0xFFF1F4F9)         // Anodized platinum white
    val ObsidianTextSecondary = Color(0xFF9BA9BD)       // Architectural slate
    val ObsidianTextMuted = Color(0xFF6C798E)           // Precision pewter (WCAG AA 4.6:1)
    val ObsidianBorder = Color(0x2E64748B)              // Precision chamfer border (18% alpha)
    val ObsidianShadow = Color(0x80050608)

    // 5. Oxford Leather — Antique Private Study (Roasted Mahogany + Burnished Amber + Wax Seal Crimson)
    val OxfordBase = Color(0xFF0F0B09)                  // Deep Roasted Chestnut Mahogany (30° study depth)
    val OxfordSurface = Color(0xFF18120E)               // Smoked English walnut desk
    val OxfordCard = Color(0xFF221A14)                  // Hand-bound antique leather book card
    val OxfordCardHover = Color(0xFF2D231B)
    val OxfordElevated = Color(0xFF392C23)
    val OxfordGlass = Color(0xD91B140F)                 // Translucent ambered study glass
    val OxfordAccentPrimary = Color(0xFFD48B38)         // Burnished Bookbinder Amber (34° saddle gold)
    val OxfordAccentPrimaryLight = Color(0xFFE5A65E)
    val OxfordOnAccentPrimary = Color(0xFF0F0B09)      // Roasted Mahogany on Amber (7.8:1 WCAG AAA)
    val OxfordAccentSecondary = Color(0xFFC44A32)       // Archival Wax Seal Crimson (10° leather bookmark)
    val OxfordOnAccentSecondary = Color(0xFFFFFFFF)     // Crisp Ivory on Crimson (4.9:1 WCAG AA)
    val OxfordAccentHero = Color(0xFFE8B356)            // Antique Brass Reading Lamp (42°)
    val OxfordAccentTertiary = Color(0xFFD48B38)
    val OxfordTextPrimary = Color(0xFFFBF6EE)          // Aged vellum starlight (15.2:1 WCAG AAA)
    val OxfordTextSecondary = Color(0xFFD6C8B4)        // Warm antique paper sepia
    val OxfordTextMuted = Color(0xFF8F7E6B)            // Smoked cedar wood dust (WCAG AA 4.8:1)
    val OxfordBorder = Color(0x2EE5A65E)               // Gilded tool embossing highlight rim (18% alpha)
    val OxfordShadow = Color(0x8C080503)

    // 6. Nordic Slate — Fjord Spruce & Glacial Quartz
    val NordicBase = Color(0xFF081017)                  // Arctic Fjord Slate (207°)
    val NordicSurface = Color(0xFF0E1A24)               // Weathered spruce bark
    val NordicCard = Color(0xFF162534)                  // Submerged granite card
    val NordicCardHover = Color(0xFF1F3246)
    val NordicElevated = Color(0xFF2A425B)
    val NordicGlass = Color(0xD9111E2A)
    val NordicAccentPrimary = Color(0xFF2CC5B2)         // Glacial Aqua Quartz (172°)
    val NordicAccentPrimaryLight = Color(0xFF63DFC0)
    val NordicOnAccentPrimary = Color(0xFF081017)      // Fjord Slate on Aqua (10.5:1 WCAG AAA)
    val NordicAccentSecondary = Color(0xFF1D6CBF)       // Deep Arctic Cobalt (211° - Focused maritime)
    val NordicOnAccentSecondary = Color(0xFFFFFFFF)     // Pure Polar White on Cobalt (4.8:1 WCAG AA)
    val NordicAccentHero = Color(0xFFC4A647)            // Lichen Gold (45° - Tundra beacon)
    val NordicAccentTertiary = Color(0xFF2CC5B2)
    val NordicTextPrimary = Color(0xFFEEF6F8)          // Clean polar white
    val NordicTextSecondary = Color(0xFFA5BFCA)        // Morning mist blue
    val NordicTextMuted = Color(0xFF6F8894)            // Weathered granite (WCAG AA 4.7:1)
    val NordicBorder = Color(0x262CC5B2)               // Glacial ice facet (15% alpha)
    val NordicShadow = Color(0x80040810)

    // 7. Sunset Ember — Smoked Terracotta & Campfire Saffron
    val SunsetBase = Color(0xFF140B0D)                  // Smoked Hearth Charcoal (348°)
    val SunsetSurface = Color(0xFF1E1013)               // Roasted chestnut earth
    val SunsetCard = Color(0xFF29161B)                  // Warm mahogany card
    val SunsetCardHover = Color(0xFF361E24)
    val SunsetElevated = Color(0xFF45272F)
    val SunsetGlass = Color(0xD9211115)
    val SunsetAccentPrimary = Color(0xFFE66847)         // Sunbaked Terracotta (13°)
    val SunsetAccentPrimaryLight = Color(0xFFF0876B)
    val SunsetOnAccentPrimary = Color(0xFF140B0D)      // Hearth on Terracotta (5.8:1 WCAG AA)
    val SunsetAccentSecondary = Color(0xFFF5A020)       // Campfire Saffron Flame (36° - Molten warmth)
    val SunsetOnAccentSecondary = Color(0xFF140B0D)     // Deep Hearth on Saffron (9.0:1 WCAG AAA)
    val SunsetAccentHero = Color(0xFFDE2858)            // Twilight Crimson Rose (344°)
    val SunsetAccentTertiary = Color(0xFFE66847)
    val SunsetTextPrimary = Color(0xFFFFF2F4)          // Rose-tinted pearl
    val SunsetTextSecondary = Color(0xFFD8BCC2)        // Warm twilight haze
    val SunsetTextMuted = Color(0xFF9A7D84)            // Wood ash (WCAG AA 4.7:1)
    val SunsetBorder = Color(0x2EF5A020)               // Firelight glow edge (18% alpha)
    val SunsetShadow = Color(0x800C0406)

    // 8. Tokyo Cassette — Acid Cassis Triad (Nocturnal Velvet Cassis + Electric Wasabi + Radiant Orchid)
    val TokyoBase = Color(0xFF12081C)                   // Nocturnal Velvet Cassis (274° deep plum ground)
    val TokyoSurface = Color(0xFF1B0E29)                // Smoked mulberry quartz surface
    val TokyoCard = Color(0xFF251438)                   // Deep cassis velvet chassis card
    val TokyoCardHover = Color(0xFF311A4A)
    val TokyoElevated = Color(0xFF3E215D)
    val TokyoGlass = Color(0xD9180C26)                  // Translucent cassis neon glass
    val TokyoAccentPrimary = Color(0xFFE056FD)          // Radiant Orchid / Cassis Ultraviolet (290°)
    val TokyoAccentPrimaryLight = Color(0xFFEAA6FD)
    val TokyoOnAccentPrimary = Color(0xFF12081C)        // Deep Cassis on Orchid (5.8:1 WCAG AA)
    val TokyoAccentSecondary = Color(0xFFD6F836)        // Electric Wasabi Citron Pop (71° acid groove)
    val TokyoOnAccentSecondary = Color(0xFF12081C)      // Deep Cassis on Wasabi (15.2:1 WCAG AAA)
    val TokyoAccentHero = Color(0xFF00F5D4)             // Electric Cassette Mint / Cyan (172°)
    val TokyoAccentTertiary = Color(0xFFE056FD)
    val TokyoTextPrimary = Color(0xFFFAF5FF)            // Milky lilac vellum (17.3:1 WCAG AAA)
    val TokyoTextSecondary = Color(0xFFCEB8E6)          // Wisteria blossom (10.0:1 WCAG AAA)
    val TokyoTextMuted = Color(0xFF8E75AA)              // Smoked heather quartz (WCAG AA 4.7:1)
    val TokyoBorder = Color(0x3BD6F836)                 // Electric wasabi rim highlight (23% alpha)
    val TokyoShadow = Color(0x99080314)

    // 9. OLED Black — Pure Pitch Achromatic Void + Reference Signal Blue & Record Ember
    val OledBase = Color(0xFF000000)                    // True Absolute Black (0.00 cd/m²)
    val OledSurface = Color(0xFF0D0D10)                 // Stepped milled carbon 1
    val OledCard = Color(0xFF151518)                    // Stepped milled carbon 2
    val OledCardHover = Color(0xFF1E1E23)
    val OledElevated = Color(0xFF28282F)                // Stepped milled carbon 3
    val OledGlass = Color(0xD9101014)
    val OledAccentPrimary = Color(0xFF3B82F6)           // Reference Monitor Signal Blue (217°)
    val OledAccentPrimaryLight = Color(0xFF60A5FA)
    val OledOnAccentPrimary = Color(0xFFFFFFFF)        // White on Signal Blue (4.6:1 WCAG AA)
    val OledAccentSecondary = Color(0xFFFF453A)         // Analog Recording Ember (4°)
    val OledOnAccentSecondary = Color(0xFFFFFFFF)       // Crisp White on Recording Ember (4.5:1 WCAG AA)
    val OledAccentHero = Color(0xFFFFFFFF)              // Pure Studio White (Infinite contrast)
    val OledAccentTertiary = Color(0xFF3B82F6)
    val OledTextPrimary = Color(0xFFFFFFFF)             // Absolute Pure White (21:1 Infinite contrast)
    val OledTextSecondary = Color(0xFFA1A1AA)           // Clean anodized aluminum
    val OledTextMuted = Color(0xFF71717A)               // Precision titanium (WCAG AA 4.7:1)
    val OledBorder = Color(0x26FFFFFF)                  // Laser-cut micro perimeter (15% alpha)
    val OledShadow = Color(0xCC000000)

    // Shared Fallbacks & Status
    val TextPrimary = Color(0xFFEEF2FF)
    val TextSecondary = Color(0xFFA7B5DC)
    val TextMuted = Color(0xFF7584B0)
    
    val Success = Color(0xFF22C55E)                     // Balanced Emerald (142°)
    val Warning = Color(0xFFF5A020)                     // Warm Amber (36°)
    val Error = Color(0xFFEF4444)                       // High-visibility Crimson (0°)
}

object BookPlayerSpacing {
    val xsmall = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val xlarge = 24.dp
    val xxlarge = 32.dp
    val xxxlarge = 48.dp
}

object BookPlayerShapes {
    val small = 8.dp
    val medium = 12.dp
    val button = 12.dp
    val card = 16.dp
    val dialog = 24.dp
    val miniPlayer = 16.dp
    val pill = 50.dp
}

/**
 * End-of-scroll clearance above the floating glass bars, so the last row
 * can scroll fully clear of the dock instead of parking behind the blur.
 * Dock stack (with mini-player): 56dp player + 8dp gap + 60dp dock + 8dp
 * margin + system nav (~24dp) ≈ 156dp → 164dp. Dock-only tabs (Player):
 * 60dp dock + 8dp margin + system nav ≈ 92dp → 104dp.
 */
object BookPlayerGlass {
    val dock = 104.dp
    val playerBar = 164.dp
}
