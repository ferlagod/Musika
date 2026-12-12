package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.model.EqCapabilities
import org.junit.Assert.assertEquals
import org.junit.Test

class EqCapabilitiesTest {
    private val caps = EqCapabilities(
        bandFrequenciesHz = listOf(60, 230, 910, 3600, 14000),
        minLevel = -1500,
        maxLevel = 1500,
        presets = emptyList(),
        bassBoostSupported = true,
    )

    @Test
    fun `ajusta perfiles guardados al numero de bandas y al rango del dispositivo`() {
        assertEquals(listOf(0, 0, 0, 0, 0), caps.fit(emptyList()))
        assertEquals(listOf(300, -1500, 1500, 0, 0), caps.fit(listOf(300, -2000, 1800)))
        assertEquals(listOf(1, 2, 3, 4, 5), caps.fit(listOf(1, 2, 3, 4, 5, 6, 7)))
    }
}
