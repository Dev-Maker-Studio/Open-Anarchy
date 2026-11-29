package com.rs.game.content.quests.area

import org.darkan.core.Logger.logInfo
import org.darkan.core.map.GeneratedWorld
import org.darkan.core.port.PortPlan
import java.io.File
import java.util.Random
import kotlin.math.roundToInt

private const val GENERATED_FILE = "generated.json"
private const val GENERATOR_VERSION = 1
private const val SEED_SALT = 0x504F5154L
private const val TIER_GROWTH = 0.2
private const val QUESTS_PER_PORT = 4
private const val SAILING = "sailing"

private class Cargo(val item: String, val skill: String, val base: Int, val slug: String, val title: String, val want: String)

private val CARGO = listOf(
    Cargo("unidentified_ranarr", "herblore", 6, "ranarr", "Ranarr for the Apothecaries", "The apothecaries inland pay well for grimy ranarr, and it only grows wild on the islands out there."),
    Cargo("unidentified_kwuarm", "herblore", 3, "kwuarm", "The Kwuarm Order", "A herbalist has a standing order for grimy kwuarm. Only one island in four grows it, two plants to an island, so you will have to look."),
    Cargo("raw_shark", "fishing", 5, "shark", "Shark off the Islands", "The cooks want raw shark. The sharks keep to the shores of about half the islands, two spots to an island."),
    Cargo(
        "lrc_rocktail_raw", "fishing", 3, "rocktail", "Rocktail on the Line",
        "Half the islands have a pair of rocktail holes. Rocktail only bite on living minerals, so mine some from a Mysterious Rock on the islands first. The kitchens will take all I can get."
    ),
    Cargo(
        "lrc_living_minerals", "mining", 9, "minerals", "Minerals from the Mysterious Rock",
        "Half the islands hold a Mysterious Rock. Every load you mine from one is three living minerals, the only bait a rocktail will take, and the fishermen here are always short."
    ),
    Cargo("maple_logs", "woodcutting", 8, "maple", "Island Maple", "The shipwright swears by island maple. Cut some out there and bring the logs back."),
)

object PortQuestPlanner {

    private fun scaled(base: Int, tier: Int) = (base * (1 + (tier - 1) * TIER_GROWTH)).roundToInt().coerceAtLeast(1)

    fun make(port: PortPlan): List<AreaQuest> {
        val tier = AreaQuestRegistry.tier(port.id)
        val skills = listOfNotNull(SAILING.takeIf { AreaQuestRegistry.skill(it) != null })
        return CARGO.shuffled(Random(port.seed xor SEED_SALT)).take(QUESTS_PER_PORT).map { cargo ->
            val amount = scaled(cargo.base, tier)
            val name = AreaQuestRegistry.objName(cargo.item).lowercase()
            AreaQuest(
                id = "${port.id}_${PORT_MASTER}_${cargo.slug}", name = "${cargo.title} (${port.name})", area = port.id, giver = PORT_MASTER, length = LENGTH_SHORT,
                summary = "The port master of ${port.name} wants $amount $name from the islands.",
                intro = listOf(cargo.want, "Sail out, gather $amount $name and hand them to me here. I pay in coin."),
                accept = "I'll fetch them.", outro = listOf("A fair haul. Here is your pay."),
                rewards = Rewards(xp = listOf(cargo.skill) + skills), steps = listOf(Step("s1", STEP_GATHER, item = cargo.item, amount = amount)),
            )
        }
    }

    fun planMissing() {
        var made = 0
        for (port in GeneratedWorld.ports) {
            val file = File(AreaQuestRegistry.directory(port.id), GENERATED_FILE)
            if (file.isFile) continue
            runCatching {
                file.parentFile.mkdirs()
                file.writeText(AreaQuestRegistry.gson.toJson(AreaQuestFile(port.id, port.seed, GENERATOR_VERSION, make(port))))
                made++
            }.onFailure { logInfo("Area quests: cannot make ${port.id}: $it") }
        }
        if (made > 0) logInfo("Area quests: made gathering quests for $made ports")
    }

    fun areas(): List<Map<String, Any?>> = GeneratedWorld.ports.map { port ->
        mapOf(
            "id" to port.id, "name" to port.name, "tier" to AreaQuestRegistry.tier(port.id), "x" to port.x, "y" to port.y, "givers" to listOf(PORT_MASTER),
            "sewer" to null, "wildDungeons" to emptyList<String>(), "neighbours" to emptyList<String>(), "localMobs" to emptyList<String>(),
            "rewards" to mapOf(LENGTH_SHORT to AreaQuestRewards.of(AreaQuest("", "", port.id, "", LENGTH_SHORT, "", emptyList(), steps = emptyList())).let {
                mapOf("questPoints" to it.questPoints, "coins" to it.coins, "xp" to it.xp)
            }),
        )
    }

    fun gatherItems(): List<Map<String, Any>> = CARGO.map { mapOf("item" to it.item, "skill" to it.skill, "minTier" to 1) }
}
