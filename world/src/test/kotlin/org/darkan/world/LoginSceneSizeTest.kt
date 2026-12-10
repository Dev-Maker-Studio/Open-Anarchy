package org.darkan.world

import org.darkan.core.model.RegionSize
import org.darkan.world.server.LoginSceneSize
import kotlin.test.Test
import kotlin.test.assertEquals

class LoginSceneSizeTest {
    private fun preferences(mapSize: Int, version: Int = 28) = IntArray(37).also {
        it[0] = version
        it[4] = mapSize
    }

    @Test
    fun `a login that asks for the small scene gets 72 tiles`() {
        assertEquals(RegionSize.SIZE_72, LoginSceneSize.of(preferences(4)))
    }

    @Test
    fun `every other map size keeps the 104 tile scene`() {
        for (mapSize in listOf(0, 1, 2, 3, 5, 255)) assertEquals(RegionSize.SIZE_104, LoginSceneSize.of(preferences(mapSize)), "map size $mapSize")
    }

    @Test
    fun `preferences of another version or too short keep the 104 tile scene`() {
        assertEquals(RegionSize.SIZE_104, LoginSceneSize.of(preferences(4, version = 27)))
        assertEquals(RegionSize.SIZE_104, LoginSceneSize.of(IntArray(0)))
        assertEquals(RegionSize.SIZE_104, LoginSceneSize.of(intArrayOf(28, 0, 0, 0)))
    }
}
