package com.exory.keyvault

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class FilterTest {
    @Test fun choosingAGroupTurnsFavoritesOff() {
        val f = Filter().toggleFav().toggleGroup("g1")
        assertFalse(f.onlyFav)
        assertEquals("g1", f.group)
    }

    @Test fun favoritesClearsGroupAndTag() {
        assertEquals(Filter(onlyFav = true), Filter(group = "g1").toggleFav())
        assertEquals(Filter(onlyFav = true), Filter(tag = "x").toggleFav())
    }

    @Test fun tappingTheActiveChipShowsAll() {
        assertTrue(Filter().toggleGroup("g1").toggleGroup("g1").isAll)
        assertTrue(Filter().toggleFav().toggleFav().isAll)
    }
}
