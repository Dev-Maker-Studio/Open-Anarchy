package org.darkan.core.river

import com.google.gson.Gson
import org.darkan.core.EnvVars
import java.io.File

object RiverRegistry {
    private class SavedRiver(val from: Int, val to: Int, val points: List<DoubleArray>)

    private class SavedBridge(val x: Int, val y: Int, val horizontal: Boolean)

    private class Saved(val rivers: List<SavedRiver>, val bridges: List<SavedBridge>)

    private val gson = Gson()

    private val file: File get() = File("./data/rivers/sector-${EnvVars.worldId}.json")

    fun load(plan: () -> RiverSystem): RiverSystem {
        if (!file.isFile) write(plan())
        return read()
    }

    private fun write(system: RiverSystem) {
        val saved = Saved(
            system.rivers.map { river -> SavedRiver(river.from, river.to, river.points.map { doubleArrayOf(it.x, it.y, it.half) }) },
            system.bridges.map { SavedBridge(it.x, it.y, it.horizontal) }
        )
        file.parentFile.mkdirs()
        file.writeText(gson.toJson(saved) + "\n")
    }

    private fun read(): RiverSystem {
        val saved = gson.fromJson(file.readText(), Saved::class.java)
        return RiverSystem(
            saved.rivers.map { river -> River(river.from, river.to, river.points.map { RiverPoint(it[0], it[1], it[2]) }) },
            saved.bridges.map { BridgePlan(it.x, it.y, it.horizontal) }
        )
    }
}
