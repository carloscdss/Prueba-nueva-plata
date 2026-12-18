package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PlantRegistryRepository
import com.example.data.PlantUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlantRegistryRepositoryTest {

  private fun repo(): PlantRegistryRepository {
    val context = ApplicationProvider.getApplicationContext<Context>()
    return PlantRegistryRepository(context)
  }

  @Test
  fun `loads ALK_6800 registry with 50 equipments and car-seal open pipes`() {
    val registry = repo().loadRegistry(PlantUnit.ALK_6800)

    assertEquals(PlantUnit.ALK_6800, registry.unit)
    assertEquals(50, registry.equipments.size)
    assertEquals(8, registry.zones.size)
    assertEquals(20, registry.pipes.size)
    assertTrue(registry.pipes.any { it.isCarSealOpen })
    assertNotNull(registry.equipments.find { it.tagDti == "D-6807" })
  }

  @Test
  fun `loads HDT_2500 registry with 35 equipments and audited mandatory tags`() {
    val registry = repo().loadRegistry(PlantUnit.HDT_2500)

    assertEquals(PlantUnit.HDT_2500, registry.unit)
    assertEquals(35, registry.equipments.size)
    assertEquals(6, registry.zones.size)
    assertEquals(17, registry.pipes.size)
    assertTrue(registry.pipes.any { it.isCarSealOpen })

    val reactor = registry.equipments.find { it.tagDti == "D-2501" }
    assertNotNull("Reactor D-2501 debe existir", reactor)
    assertEquals("Z3_HORNO_REACTOR", reactor?.zone)
    assertEquals("2500-1-50-0003", reactor?.lamina)
    assertEquals("R-2501", reactor?.alias)

    val reboiler = registry.equipments.find { it.tagDti == "B-2502" }
    assertNotNull("Horno rehervidor B-2502 debe existir", reboiler)
    assertEquals("2500-1-50-0007", reboiler?.lamina)

    val picSplit = registry.controlLoops.find { it.tag.contains("PIC-283") }
    assertNotNull("Lazo split-range PIC-283A/B debe existir", picSplit)
  }
}
