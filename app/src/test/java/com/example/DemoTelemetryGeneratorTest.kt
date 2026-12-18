package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.DemoTelemetryGenerator
import com.example.data.PlantRegistryRepository
import com.example.data.PlantUnit
import com.example.data.SimulationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DemoTelemetryGeneratorTest {

  private val repo by lazy {
    PlantRegistryRepository(ApplicationProvider.getApplicationContext<Context>())
  }

  @Test
  fun `normal mode stays inside alarm limits when no alarm is forced`() {
    val registry = repo.loadRegistry(PlantUnit.HDT_2500)
    val snapshot =
      DemoTelemetryGenerator.generateSnapshot(
        registry = registry,
        tick = 10L,
        mode = SimulationMode.DEMO_NORMAL,
        forcedAlarmEquipment = null,
      )

    assertTrue(snapshot.isNotEmpty())
    snapshot.values.forEach { tv ->
      assertFalse("Tag ${tv.tag} no debería alarmar en modo normal", tv.alarm)
      assertTrue(
        "Tag ${tv.tag} (${tv.value}) fuera de [${tv.minAlarm}, ${tv.maxAlarm}]",
        tv.value >= tv.minAlarm && tv.value <= tv.maxAlarm,
      )
    }
  }

  @Test
  fun `forced alarm on D-2501 triggers out-of-range alarm on primary instrument`() {
    val registry = repo.loadRegistry(PlantUnit.HDT_2500)
    val reactor = registry.equipments.first { it.tagDti == "D-2501" }
    val primaryTag = reactor.instruments.first()

    val snapshot =
      DemoTelemetryGenerator.generateSnapshot(
        registry = registry,
        tick = 5L,
        mode = SimulationMode.DEMO_NORMAL,
        forcedAlarmEquipment = "D-2501",
      )

    val tv = snapshot[primaryTag]
    assertNotNull(tv)
    assertTrue(tv!!.alarm)
    assertEquals("alarm", tv.quality)
    assertTrue(tv.value > tv.maxAlarm)
  }

  @Test
  fun `regeneration mode shifts HDT-2500 split-range PIC-283A and PIC-283B`() {
    val registry = repo.loadRegistry(PlantUnit.HDT_2500)
    val snapshot =
      DemoTelemetryGenerator.generateSnapshot(
        registry = registry,
        tick = 12L,
        mode = SimulationMode.DEMO_REGEN,
        forcedAlarmEquipment = null,
      )

    val picA = snapshot["PIC-283A"]
    val picB = snapshot["PIC-283B"]
    val pt283 = snapshot["PT-283"]
    val ti2504 = snapshot["TI-2504"]

    assertNotNull(picA)
    assertNotNull(picB)
    assertNotNull(pt283)
    assertNotNull(ti2504)

    assertEquals(0.0, picA!!.value, 0.01)
    assertTrue("PIC-283B (${picB!!.value}) debe estar alrededor de 42%", picB.value in 38.5..45.5)
    assertTrue("PT-283 (${pt283!!.value}) debe estar alrededor de 445 psig", pt283.value in 440.5..449.5)
    assertTrue("TI-2504 (${ti2504!!.value}) debe estar alrededor de 365 °C", ti2504.value in 362.5..367.5)
  }
}
