package org.darkan.world.server

import org.darkan.core.model.RegionSize

/**
 * The scene size a world login asks for.
 *
 * The client sends its preferences with the world login: a version byte, then one byte per preference, the map size
 * fourth among them (0 is the 104-tile scene, 4 the 72-tile one). The world built every player a 104-tile scene whatever
 * the client asked. A browser with little memory (Edge on Xbox One ends a tab near 400 MB) cannot hold that scene of a
 * generated city, so its client asks for the small one and gets it. Every other value keeps the 104-tile scene: the
 * larger sizes cost the world more chunks per player and no client here asks for them.
 */
object LoginSceneSize {
    private const val VERSION = 28
    private const val MAP_SIZE_AT = 4
    private const val SMALL_SCENE = 4

    @JvmStatic
    fun of(preferences: IntArray): RegionSize {
        val asksSmall = preferences.getOrNull(0) == VERSION && preferences.getOrNull(MAP_SIZE_AT) == SMALL_SCENE
        return if (asksSmall) RegionSize.SIZE_72 else RegionSize.SIZE_104
    }
}
