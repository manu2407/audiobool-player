package com.book.player.ui.settings

/**
 * Release identity — single source of truth for every user-visible version
 * string. Codename scheme: the Hidden Levels. Each release is named after one
 * of gaming's legendary secrets, because the About page is our splash screen:
 * rarely visited, obsessively rewarded. 0.9.0 "Splash" honors Minecraft's
 * yellow title text — small, bouncing, beloved only by whoever finds it.
 */
object BookPlayerRelease {
    const val VERSION_CODE = 11
    const val VERSION_NAME = "0.1.0"
    const val VERSION_CODENAME = "Sravana"
    const val VERSION_LABEL = "v0.1 \"Sravana\""
}

/** The five secrets buried in the About goldmine. */
enum class AboutSecret(val id: String, val hint: String, val reveal: String) {
    SPLASH_TAPPER(
        id = "splash",
        hint = "Tap something yellow 10 times",
        reveal = "Splash enthusiast — the yellow text fears you now."
    ),
    PATIENT_VERSION(
        id = "version",
        hint = "Good things come to those who hold still",
        reveal = "Patient zero — the cake is a lie, but your backup isn't."
    ),
    SEVEN_TAPS(
        id = "logo",
        hint = "Knock 7 times on the front door",
        reveal = "\u25C9_\u25C9 Herobrine counted your books and approves."
    ),
    TRUST_FALL(
        id = "trust",
        hint = "Poke the promise 5 times",
        reveal = "Trust, but verify — it really is all on-device."
    ),
    SECRET_WORD(
        id = "word",
        hint = "Whisper a forbidden word into search",
        reveal = "Wordkeeper — herobrine, splash, cake, pigstep… you knew."
    );
}

/** Words that turn the Settings search box into a secret door. */
val SECRET_SEARCH_WORDS: Set<String> = setOf("herobrine", "splash", "cake", "pigstep", "minceraft")

/** Settings KV key holding the found-secret ids as a sorted CSV. */
const val SECRETS_STORE_KEY = "easter_eggs_found"

/** Settings KV key marking the one-time 5/5 crowning celebration. */
const val CROWNED_STORE_KEY = "easter_eggs_crowned"

/** Yellow splash lines, Minecraft-tradition: short, bouncing, 1% ultra-rare. */
val SPLASH_LINES: List<String> = listOf(
    "Also try putting the phone down!",
    "100% local, 0% cloud!",
    "Herobrine never listened here!",
    "There and back again!",
    "Don't panic! Your place is saved.",
    "Tuned for narration!",
    "The cake is a lie, your library isn't!",
    "Pigstep not included!",
    "Now with 24 passing tests!",
    "Shire-approved listening!",
    "Powered by stubbornness!",
    "Your bookmarks miss you!"
)

/** The legendary typo. Rolls at 1% — if you see it, screenshot it. */
const val ULTRA_RARE_SPLASH = "Minceraft!"

/** Completionists earn a permanent 13th line on the board. */
const val COMPLETIONIST_SPLASH = "Completionist!"

/** Pure 1% gate, kept separate from Random so it unit-tests deterministically. */
fun isUltraRareRoll(value: Float): Boolean = value < 0.01f

fun rollUltraRare(random: java.util.Random = java.util.Random()): Boolean =
    isUltraRareRoll(random.nextFloat())

/** Taps cycle the board; the roll can interrupt with the ultra-rare. */
fun splashForTap(tapCount: Int, ultraRare: Boolean): String =
    if (ultraRare) ULTRA_RARE_SPLASH
    else SPLASH_LINES[tapCount % SPLASH_LINES.size]

/** The tap board. Completion appends the golden line — a visible payoff. */
fun splashBoard(complete: Boolean): List<String> =
    if (complete) SPLASH_LINES + COMPLETIONIST_SPLASH else SPLASH_LINES

fun parseSecretsFound(csv: String?): Set<String> =
    csv.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

fun withSecretFound(found: Set<String>, id: String): String =
    (found + id).sorted().joinToString(",")
