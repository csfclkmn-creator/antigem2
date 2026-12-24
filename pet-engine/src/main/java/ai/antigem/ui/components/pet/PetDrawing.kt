package ai.antigem.ui.components.pet

import ai.antigem.i18n.L

/** Every pet. [id] is what Settings saves; [emoji] follows its name in "I'm …!", [treatEmoji] is on the menu's Treat chip. */
enum class PetKind(val id: String, val emoji: String, val treatEmoji: String, val specialEmoji: String) {
    GEMMY("gemmy", "💜", "⭐", "✨"),
    KITSU("kitsu", "🦊", "🍣", "🔥"),
    FROST("frost", "🐻‍❄️", "🐟", "🪓"),
    BEEP("beep", "🤖", "🔋", "📡"),
    MOCHI("mochi", "🐱", "🥛", "😽"),
    CINDER("cinder", "🐉", "🌶️", "🔥"),
    MIST("mist", "👻", "🍬", "🌫️"),
    LOTL("lotl", "🦎", "🦐", "🫧"),
    /** A picture pet from a pet pack (its saved pack ID); its name, treat and move come from the pack. */
    PACK("pack", "🐾", "🍪", "✨");

    val displayName: String get() = when (this) {
        GEMMY -> L.pets.gemmy.name
        KITSU -> L.pets.kitsu.name
        FROST -> L.pets.frost.name
        BEEP -> L.pets.beep.name
        MOCHI -> L.pets.mochi.name
        CINDER -> L.pets.cinder.name
        MIST -> L.pets.mist.name
        LOTL -> L.pets.lotl.name
        PACK -> L.pets.packs.kindName
    }

    /** A few words under the name in the pet grid. */
    val tag: String get() = when (this) {
        GEMMY -> L.pets.gemmy.tag
        KITSU -> L.pets.kitsu.tag
        FROST -> L.pets.frost.tag
        BEEP -> L.pets.beep.tag
        MOCHI -> L.pets.mochi.tag
        CINDER -> L.pets.cinder.tag
        MIST -> L.pets.mist.tag
        LOTL -> L.pets.lotl.tag
        PACK -> L.pets.packs.kindTag
    }

    /** What it is and does (the pet's own settings page). */
    val about: String get() = when (this) {
        GEMMY -> L.pets.gemmy.about
        KITSU -> L.pets.kitsu.about
        FROST -> L.pets.frost.about
        BEEP -> L.pets.beep.about
        MOCHI -> L.pets.mochi.about
        CINDER -> L.pets.cinder.about
        MIST -> L.pets.mist.about
        LOTL -> L.pets.lotl.about
        PACK -> L.pets.packs.kindAbout
    }

    /** The color sets (palette index = position); each pet's art has the same count. */
    val lookNames: List<String> get() = when (this) {
        GEMMY -> listOf(L.pets.looks.classic, L.pets.looks.mint, L.pets.looks.sunset, L.pets.looks.midnight)
        KITSU -> listOf(L.pets.looks.amber, L.pets.looks.snow, L.pets.looks.spirit, L.pets.looks.shadow)
        FROST -> listOf(L.pets.looks.polar, L.pets.looks.arctic, L.pets.looks.honey, L.pets.looks.cocoa)
        BEEP -> listOf(L.pets.looks.silver, L.pets.looks.retro, L.pets.looks.rose, L.pets.looks.gold)
        MOCHI -> listOf(L.pets.looks.snow, L.pets.looks.ginger, L.pets.looks.tuxedo, L.pets.looks.tabby)
        CINDER -> listOf(L.pets.looks.ember, L.pets.looks.jade, L.pets.looks.sapphire, L.pets.looks.amethyst)
        MIST -> listOf(L.pets.looks.classic, L.pets.looks.mint, L.pets.looks.lilac, L.pets.looks.pumpkin)
        LOTL -> listOf(L.pets.looks.pink, L.pets.looks.wild, L.pets.looks.gold, L.pets.looks.blue)
        PACK -> emptyList()
    }

    /** The pet's one extra choice (tail count, axe, bell), or null. */
    val optionLabel: String? get() = when (this) {
        KITSU -> L.pets.kitsu.option
        FROST -> L.pets.frost.option
        MOCHI -> L.pets.mochi.option
        else -> null
    }

    val optionValues: List<String> get() = when (this) {
        KITSU -> listOf("1", "3", "5", "7", "9")
        FROST, MOCHI -> listOf(L.common.on, L.common.off)
        else -> emptyList()
    }

    val defaultOption: Int get() = when (this) {
        KITSU -> 4 // nine tails
        else -> 0
    }

    /** The signature move's name on the long-press menu and in Settings. */
    fun specialLabel(look: PetLook): String = when (this) {
        GEMMY -> L.pets.gemmy.special
        KITSU -> L.pets.kitsu.special
        FROST -> if (look.option(this) == 0) L.pets.frost.special else L.pets.frost.specialNoAxe
        BEEP -> L.pets.beep.special
        MOCHI -> L.pets.mochi.special
        CINDER -> L.pets.cinder.special
        MIST -> L.pets.mist.special
        LOTL -> L.pets.lotl.special
        PACK -> L.pets.packs.special
    }

    companion object {
        fun of(id: String?): PetKind = entries.firstOrNull { it.id == id } ?: GEMMY
        /** The code-drawn pets (the gallery's first part). */
        val drawn: List<PetKind> get() = entries.filter { it != PACK }
    }
}

/** One pet's look: color set, its extra option (-1 = the pet's default) and a nickname ("" = its own name). */
data class PetLook(val palette: Int = 0, val option: Int = -1, val nickname: String = "") {
    fun option(kind: PetKind): Int = if (option in kind.optionValues.indices) option else kind.defaultOption
    fun name(kind: PetKind): String = nickname.trim().ifEmpty { kind.displayName }
}

/** Ready-made battery / smoothness settings: still after [restAfter] s (0 = never), hover and moving frame rates. */
enum class PetPower(val restAfter: Int, val idleFps: Int, val moveFps: Int) {
    SAVER(2, 20, 30),
    BALANCED(5, 30, 0),
    LIVELY(15, 30, 0),
    ALWAYS(0, 30, 0)
}

/** Builds the art for [kind] in [look] at [d] px per dp (already times the user's size). */
fun createPetArt(kind: PetKind, look: PetLook, d: Float): PetArt {
    val p = look.palette.coerceIn(0, 3)
    val o = look.option(kind)
    return when (kind) {
        PetKind.GEMMY -> GemmyArt(d, p)
        PetKind.KITSU -> KitsuArt(d, p, tails = intArrayOf(1, 3, 5, 7, 9)[o.coerceIn(0, 4)])
        PetKind.FROST -> FrostArt(d, p, axe = o == 0)
        PetKind.BEEP -> BeepArt(d, p)
        PetKind.MOCHI -> MochiArt(d, p, bell = o == 0)
        PetKind.CINDER -> CinderArt(d, p)
        PetKind.MIST -> MistArt(d, p)
        PetKind.LOTL -> LotlArt(d, p)
        PetKind.PACK -> GemmyArt(d, p) // a pack needs its id: see createArtFor
    }
}

/** What a pet says. Shared lines for everyone, plus each pet's own hello, taps, signature move and treat. */
class PetLines(
    private val kind: PetKind,
    private val petName: String,
    private val axe: Boolean = true,
    /** A picture pet's own lines by kind (hello, tap, work, done...): used first. */
    private val custom: Map<String, List<String>> = emptyMap(),
    private val emoji: String = kind.emoji,
    private val special: String = ""
) {
    private fun c(key: String): String? = custom[key]?.randomOrNull()?.replace("{name}", petName)

    fun name(): String = c("name") ?: L.pets.common.imName(petName, emoji)

    fun hello(): String = c("hello") ?: when (kind) {
        PetKind.GEMMY -> listOf("Hi! 👋", L.components.floatingMascot.heyThere, L.components.floatingMascot.helloFriend).random()
        PetKind.KITSU -> listOf("Hi! 👋", L.pets.kitsu.hello).random()
        PetKind.FROST -> listOf("Hi! 👋", L.pets.frost.hello).random()
        PetKind.BEEP -> listOf("Hi! 👋", L.pets.beep.hello).random()
        PetKind.MOCHI -> listOf("Hi! 👋", L.pets.mochi.hello).random()
        PetKind.CINDER -> listOf("Hi! 👋", L.pets.cinder.hello).random()
        PetKind.MIST -> listOf("Hi! 👋", L.pets.mist.hello).random()
        PetKind.LOTL -> listOf("Hi! 👋", L.pets.lotl.hello).random()
        PetKind.PACK -> listOf("Hi! 👋", L.components.floatingMascot.heyThere, L.components.floatingMascot.helloFriend).random()
    }

    fun tap(): String = c("tap") ?: (
        when (kind) {
            PetKind.GEMMY -> listOf(
                L.components.floatingMascot.heheThatTickles, L.components.floatingMascot.needAHand,
                L.components.floatingMascot.letsBuildSomethingCool, L.components.floatingMascot.bugsWhere,
                L.components.floatingMascot.youreDoingGreat, L.components.floatingMascot.coffeeBreak
            )
            PetKind.KITSU -> listOf(L.pets.kitsu.tap1, L.pets.kitsu.tap2, L.pets.kitsu.tap3, L.pets.kitsu.tap4, L.pets.kitsu.tap5)
            PetKind.FROST -> listOf(L.pets.frost.tap1, L.pets.frost.tap2, L.pets.frost.tap3, L.pets.frost.tap4, L.pets.frost.tap5)
            PetKind.BEEP -> listOf(L.pets.beep.tap1, L.pets.beep.tap2, L.pets.beep.tap3, L.pets.beep.tap4, L.pets.beep.tap5)
            PetKind.MOCHI -> listOf(L.pets.mochi.tap1, L.pets.mochi.tap2, L.pets.mochi.tap3, L.pets.mochi.tap4, L.pets.mochi.tap5)
            PetKind.CINDER -> listOf(L.pets.cinder.tap1, L.pets.cinder.tap2, L.pets.cinder.tap3, L.pets.cinder.tap4, L.pets.cinder.tap5)
            PetKind.MIST -> listOf(L.pets.mist.tap1, L.pets.mist.tap2, L.pets.mist.tap3, L.pets.mist.tap4, L.pets.mist.tap5)
            PetKind.LOTL -> listOf(L.pets.lotl.tap1, L.pets.lotl.tap2, L.pets.lotl.tap3, L.pets.lotl.tap4, L.pets.lotl.tap5)
            PetKind.PACK -> listOf(L.components.floatingMascot.heheThatTickles, L.components.floatingMascot.needAHand, L.components.floatingMascot.youreDoingGreat)
        } + name()
        ).random()

    fun special(): String = c("special") ?: when (kind) {
        PetKind.GEMMY -> L.pets.gemmy.specialLine
        PetKind.KITSU -> L.pets.kitsu.specialLine
        PetKind.FROST -> if (axe) L.pets.frost.specialLine else L.pets.frost.specialLineNoAxe
        PetKind.BEEP -> L.pets.beep.specialLine
        PetKind.MOCHI -> L.pets.mochi.specialLine
        PetKind.CINDER -> L.pets.cinder.specialLine
        PetKind.MIST -> L.pets.mist.specialLine
        PetKind.LOTL -> L.pets.lotl.specialLine
        PetKind.PACK -> special.ifEmpty { "✨" }
    }

    /** The second half of a two-part move (the ghost coming back, the bubble popping). */
    fun special2(): String = when (kind) {
        PetKind.MIST -> L.pets.mist.specialLine2
        PetKind.LOTL -> L.pets.lotl.pop
        else -> special()
    }

    fun eat(): String = c("eat") ?: listOf(
        L.pets.common.yum,
        when (kind) {
            PetKind.GEMMY -> L.pets.gemmy.eat
            PetKind.KITSU -> L.pets.kitsu.eat
            PetKind.FROST -> L.pets.frost.eat
            PetKind.BEEP -> L.pets.beep.eat
            PetKind.MOCHI -> L.pets.mochi.eat
            PetKind.CINDER -> L.pets.cinder.eat
            PetKind.MIST -> L.pets.mist.eat
            PetKind.LOTL -> L.pets.lotl.eat
            PetKind.PACK -> L.pets.common.yum
        }
    ).random()

    fun work(): String = c("work") ?: listOf(
        L.components.floatingMascot.onIt, "Thinking… 🤔", L.components.floatingMascot.agentIsCooking,
        when (kind) {
            PetKind.GEMMY -> L.components.floatingMascot.onIt
            PetKind.KITSU -> L.pets.kitsu.work
            PetKind.FROST -> L.pets.frost.work
            PetKind.BEEP -> L.pets.beep.work
            PetKind.MOCHI -> L.pets.mochi.work
            PetKind.CINDER -> L.pets.cinder.work
            PetKind.MIST -> L.pets.mist.work
            PetKind.LOTL -> L.pets.lotl.work
            PetKind.PACK -> L.components.floatingMascot.onIt
        }
    ).random()

    fun grab(): String = c("grab") ?: listOf("Woah! 😲", L.components.floatingMascot.whereAreWeGoing, L.components.floatingMascot.upWeGo, L.components.floatingMascot.carefulWithMe).random()
    fun fling(): String = c("fling") ?: listOf("Wheeee! 🚀", "Yaaay! 🎢", L.components.floatingMascot.woohoo).random()
    fun ouch(): String = c("ouch") ?: listOf("Ouch! 💫", L.components.floatingMascot.oof, "Bonk! 🤕").random()
    fun dizzy(): String = c("dizzy") ?: listOf(L.components.floatingMascot.woahDizzy, L.components.floatingMascot.theRoomIsSpinning).random()
    fun angry(): String = c("angry") ?: listOf(L.components.floatingMascot.heyStopPoking, L.components.floatingMascot.grrThatsEnough).random()
    fun wake(): String = c("wake") ?: listOf(L.components.floatingMascot.huhImAwake, L.components.floatingMascot.fiveMoreMinutes, L.components.floatingMascot.whaOhHi).random()
    fun done(): String = c("done") ?: listOf("Done! ✨", L.components.floatingMascot.taDa, L.components.floatingMascot.allFinished).random()
    fun dance(): String = c("dance") ?: L.components.floatingMascot.letsDance
    fun nap(): String = c("nap") ?: L.components.floatingMascot.napTime
    fun bye(): String = c("bye") ?: L.components.floatingMascot.byeBye
    /** A chat waits for the user ([appLine] is the app's own "X needs you"). */
    fun waiting(chatTitle: String, appLine: String): String = c("waiting")?.replace("{chat}", chatTitle) ?: appLine
    fun failed(line: String): String = c("error") ?: line

    companion object {
        val EMPTY get() = PetLines(PetKind.GEMMY, "Gemmy")
    }
}
