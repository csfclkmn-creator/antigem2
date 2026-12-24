package ai.antigem.ui.components.pet

import ai.antigem.i18n.L
import org.json.JSONObject

/**
 * Settings → Pets (saved as one JSON text). On/off stays the old "Gemmy enabled" switch, so existing choices carry over.
 * [restAfterS] / [sleepAfterS] 0 = never; [moveFps] 0 = every screen frame; [activity] 0 off … 3 often.
 * [outside]: also over the home screen and other apps (PetFloating), [outsideWhen] [OUTSIDE_ALWAYS] or [OUTSIDE_WORKING].
 * [outsideDoubleTap]: what a double-tap on it does there: [TAP_NOTHING] (it spins), [TAP_FLOAT] / [TAP_APP] (the chat
 * that needs the user, in the floating window / in AntiGem).
 */
data class PetSettings(
    val kind: PetKind = PetKind.GEMMY,
    val size: Float = 1f,
    val opacity: Float = 1f,
    val activity: Int = 2,
    val wander: Boolean = true,
    val sleepAfterS: Int = 50,
    val speech: Boolean = true,
    val bubbleTime: Float = 1f,
    val agentReact: Boolean = true,
    val haptics: Boolean = true,
    val effects: Boolean = true,
    val hideWithKeyboard: Boolean = false,
    val restAfterS: Int = 5,
    val idleFps: Int = 30,
    val moveFps: Int = 0,
    val outside: Boolean = false,
    val outsideWhen: Int = OUTSIDE_ALWAYS,
    val outsideDoubleTap: Int = TAP_NOTHING,
    val looks: Map<PetKind, PetLook> = emptyMap(),
    /** The picture pet shown when [kind] is [PetKind.PACK]. */
    val packId: String = "",
    /** Each picture pet's own look (colours, speed, mirror, size, name). */
    val packLooks: Map<String, ai.antigem.ui.components.pet.pack.PackLook> = emptyMap(),
    /** Picture pets while an agent works: 0 full, 1 calm (short bursts), 2 still. */
    val workAnim: Int = 1
) {
    fun look(k: PetKind = kind): PetLook = looks[k] ?: PetLook()
    fun withLook(k: PetKind, look: PetLook) = copy(looks = looks + (k to look))
    fun packLook(id: String = packId): ai.antigem.ui.components.pet.pack.PackLook = packLooks[id] ?: ai.antigem.ui.components.pet.pack.PackLook()
    fun withPackLook(id: String, l: ai.antigem.ui.components.pet.pack.PackLook) = copy(packLooks = packLooks + (id to l))
    /** Shows the picture pet [id]. */
    fun withPack(id: String) = copy(kind = PetKind.PACK, packId = id)
    val usesPack: Boolean get() = kind == PetKind.PACK && packId.isNotEmpty()

    /** The pet's name as shown (nickname, the pack's name, or the pet's own). */
    fun displayName(): String = if (kind == PetKind.PACK) {
        packLook().nickname.trim().ifEmpty { ai.antigem.ui.components.pet.pack.PetPacks.info(packId)?.name ?: L.pets.packs.kindName }
    } else look().name(kind)

    /** The preset these values match, or null (custom). */
    val power: PetPower? get() = PetPower.entries.firstOrNull { it.restAfter == restAfterS && it.idleFps == idleFps && it.moveFps == moveFps }
    fun withPower(p: PetPower) = copy(restAfterS = p.restAfter, idleFps = p.idleFps, moveFps = p.moveFps)

    internal fun tuning() = PetTuning(
        restAfterS = if (restAfterS <= 0) NEVER_S else restAfterS.toFloat(),
        sleepAfterS = if (sleepAfterS <= 0) NEVER_S else sleepAfterS.toFloat(),
        trickEvery = when (activity) {
            0 -> 0f
            1 -> 2f
            3 -> 0.5f
            else -> 1f
        },
        wander = wander,
        speech = speech,
        bubbleTime = bubbleTime,
        agentReact = agentReact,
        haptics = haptics,
        effects = effects,
        idleFps = idleFps,
        moveFps = moveFps
    )

    fun toJson(): String = JSONObject().apply {
        put("kind", kind.id)
        put("size", size.toDouble())
        put("opacity", opacity.toDouble())
        put("activity", activity)
        put("wander", wander)
        put("sleepAfter", sleepAfterS)
        put("speech", speech)
        put("bubble", bubbleTime.toDouble())
        put("agent", agentReact)
        put("haptics", haptics)
        put("effects", effects)
        put("hideKb", hideWithKeyboard)
        put("restAfter", restAfterS)
        put("idleFps", idleFps)
        put("moveFps", moveFps)
        put("outside", outside)
        put("outsideWhen", outsideWhen)
        put("outsideTap", outsideDoubleTap)
        put("looks", JSONObject().apply {
            looks.forEach { (k, l) -> put(k.id, JSONObject().put("p", l.palette).put("o", l.option).put("n", l.nickname)) }
        })
        put("pack", packId)
        put("workAnim", workAnim)
        put("packLooks", JSONObject().apply {
            packLooks.forEach { (id, l) ->
                put(id, JSONObject().put("l", l.look).put("h", l.hue.toDouble()).put("s", l.sat.toDouble()).put("b", l.bright.toDouble())
                    .put("sp", l.speed.toDouble()).put("m", l.mirror).put("z", l.size.toDouble()).put("n", l.nickname).put("sources", JSONObject(l.stateSources)))
            }
        })
    }.toString()

    companion object {
        val SIZES = 0.6f..1.6f
        val OPACITIES = 0.35f..1f
        val REST_AFTER = listOf(2, 5, 10, 15, 30, 60, 0)
        val SLEEP_AFTER = listOf(30, 50, 120, 300, 0)
        val IDLE_FPS = listOf(15, 20, 30, 60)
        val MOVE_FPS = listOf(30, 60, 0)
        /** Outside AntiGem: always, or only while an agent works. */
        const val OUTSIDE_ALWAYS = 0
        const val OUTSIDE_WORKING = 1
        /** Double-tap over other apps: nothing new (it spins), the chat in the floating window, or in AntiGem. */
        const val TAP_NOTHING = 0
        const val TAP_FLOAT = 1
        const val TAP_APP = 2

        fun fromJson(json: String?): PetSettings {
            if (json.isNullOrBlank()) return PetSettings()
            return runCatching {
                val o = JSONObject(json)
                val looks = HashMap<PetKind, PetLook>()
                o.optJSONObject("looks")?.let { lo ->
                    lo.keys().forEach { id ->
                        val k = PetKind.entries.firstOrNull { it.id == id } ?: return@forEach
                        val l = lo.optJSONObject(id) ?: return@forEach
                        looks[k] = PetLook(
                            palette = l.optInt("p", 0).coerceIn(0, 3),
                            option = l.optInt("o", -1),
                            nickname = l.optString("n", "").take(24)
                        )
                    }
                }
                val packLooks = HashMap<String, ai.antigem.ui.components.pet.pack.PackLook>()
                o.optJSONObject("packLooks")?.let { pl ->
                    pl.keys().forEach { id ->
                        val l = pl.optJSONObject(id) ?: return@forEach
                        packLooks[id] = ai.antigem.ui.components.pet.pack.PackLook(
                            look = l.optInt("l", 0).coerceIn(0, 8),
                            hue = l.optDouble("h", 0.0).toFloat().coerceIn(-180f, 180f),
                            sat = l.optDouble("s", 1.0).toFloat().coerceIn(0f, 2f),
                            bright = l.optDouble("b", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
                            stateSources = buildMap {
                                val sources = l.optJSONObject("sources")
                                val states = ai.antigem.ui.components.pet.pack.PackStates.ALL
                                for (state in states) {
                                    val source = sources?.optString(state) ?: continue
                                    if (source in states && source != state) put(state, source)
                                }
                            },
                            speed = l.optDouble("sp", 1.0).toFloat().coerceIn(0.25f, 3f),
                            mirror = l.optBoolean("m", false),
                            size = l.optDouble("z", 1.0).toFloat().coerceIn(0.5f, 2f),
                            nickname = l.optString("n", "").take(24)
                        )
                    }
                }
                val packId = o.optString("pack", "")
                val kind0 = PetKind.of(o.optString("kind"))
                PetSettings(
                    kind = if (kind0 == PetKind.PACK && packId.isEmpty()) PetKind.GEMMY else kind0,
                    size = o.optDouble("size", 1.0).toFloat().coerceIn(SIZES.start, SIZES.endInclusive),
                    opacity = o.optDouble("opacity", 1.0).toFloat().coerceIn(OPACITIES.start, OPACITIES.endInclusive),
                    activity = o.optInt("activity", 2).coerceIn(0, 3),
                    wander = o.optBoolean("wander", true),
                    sleepAfterS = o.optInt("sleepAfter", 50).coerceAtLeast(0),
                    speech = o.optBoolean("speech", true),
                    bubbleTime = o.optDouble("bubble", 1.0).toFloat().coerceIn(0.5f, 2.5f),
                    agentReact = o.optBoolean("agent", true),
                    haptics = o.optBoolean("haptics", true),
                    effects = o.optBoolean("effects", true),
                    hideWithKeyboard = o.optBoolean("hideKb", false),
                    restAfterS = o.optInt("restAfter", 5).coerceAtLeast(0),
                    idleFps = o.optInt("idleFps", 30).coerceIn(10, 120),
                    moveFps = o.optInt("moveFps", 0).coerceIn(0, 120),
                    outside = o.optBoolean("outside", false),
                    outsideWhen = o.optInt("outsideWhen", OUTSIDE_ALWAYS).coerceIn(OUTSIDE_ALWAYS, OUTSIDE_WORKING),
                    outsideDoubleTap = o.optInt("outsideTap", TAP_NOTHING).coerceIn(TAP_NOTHING, TAP_APP),
                    looks = looks,
                    packId = packId,
                    packLooks = packLooks,
                    workAnim = o.optInt("workAnim", 1).coerceIn(0, 2)
                )
            }.getOrDefault(PetSettings())
        }
    }
}

/**
 * The art for the pet in [s]: a picture pet from its pack, or a code-drawn one. A pack that is missing (deleted) or
 * still being prepared shows Gemmy meanwhile. [live]: the pet on screen (not a Settings preview): it may ask for the
 * pack to be prepared again at the size it is shown.
 */
internal fun createArtFor(s: PetSettings, d: Float, live: Boolean = true): PetArt {
    if (s.kind == PetKind.PACK) {
        val lp = ai.antigem.ui.components.pet.pack.PetPacks.load(s.packId)
        if (lp != null) return ai.antigem.ui.components.pet.pack.SpritePetArt(d, lp, s.packLook(), s.workAnim, live)
        return createPetArt(PetKind.GEMMY, PetLook(), d)
    }
    return createPetArt(s.kind, s.look(), d)
}

/** Picture pet [packId] in [look] (Settings previews). */
internal fun createPackArt(packId: String, look: ai.antigem.ui.components.pet.pack.PackLook, workAnim: Int, d: Float): PetArt? =
    ai.antigem.ui.components.pet.pack.PetPacks.load(packId)?.let { ai.antigem.ui.components.pet.pack.SpritePetArt(d, it, look, workAnim, live = false) }

/** What the pet in [s] says (a picture pet: its pack's lines, AntiGem's own where it has none). */
internal fun linesFor(s: PetSettings): PetLines = if (s.kind == PetKind.PACK) packLines(s.packId, s.displayName())
else PetLines(s.kind, s.look().name(s.kind), axe = s.look().option(s.kind) == 0)

internal fun packLines(packId: String, name: String): PetLines {
    val m = ai.antigem.ui.components.pet.pack.PetPacks.load(packId)?.manifest
    return PetLines(PetKind.PACK, name, custom = m?.ext?.lines.orEmpty(), emoji = m?.ext?.emoji ?: PetKind.PACK.emoji,
        special = m?.ext?.specialLine.orEmpty())
}

/** The menu's signature-move and treat chips. */
internal class PetMenuLabels(val specialEmoji: String, val specialLabel: String, val treatEmoji: String)

internal fun menuLabelsFor(s: PetSettings): PetMenuLabels {
    if (s.kind == PetKind.PACK) {
        val ext = ai.antigem.ui.components.pet.pack.PetPacks.load(s.packId)?.manifest?.ext
        return PetMenuLabels(ext?.specialEmoji ?: PetKind.PACK.specialEmoji, ext?.specialName?.ifEmpty { null } ?: L.pets.packs.special, ext?.treat ?: PetKind.PACK.treatEmoji)
    }
    return PetMenuLabels(s.kind.specialEmoji, s.kind.specialLabel(s.look()), s.kind.treatEmoji)
}
