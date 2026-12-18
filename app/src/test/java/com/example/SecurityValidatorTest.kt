package com.example

import com.example.data.SecuritySettings
import com.example.data.SecurityValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityValidatorTest {

  @Test
  fun `validateBrokerUrl accepts valid wss and ws URLs and rejects invalid schemes`() {
    assertTrue(SecurityValidator.validateBrokerUrl("wss://192.168.1.50:9001/mqtt").isSuccess)
    assertTrue(SecurityValidator.validateBrokerUrl("ws://192.168.1.50:9001").isSuccess)

    assertTrue(SecurityValidator.validateBrokerUrl("").isFailure)
    assertTrue(SecurityValidator.validateBrokerUrl("wss://host con espacios:9001").isFailure)
    assertTrue(SecurityValidator.validateBrokerUrl("http://192.168.1.50:9001").isFailure)
    assertTrue(SecurityValidator.validateBrokerUrl("wss:///mqtt").isFailure)
  }

  @Test
  fun `isUnencryptedWs flags ws only and validateRestUrl accepts http and https`() {
    assertTrue(SecurityValidator.isUnencryptedWs("ws://localhost:9001"))
    assertFalse(SecurityValidator.isUnencryptedWs("wss://localhost:9001"))

    assertTrue(SecurityValidator.validateRestUrl("https://192.168.1.50/").isSuccess)
    assertEquals("https://192.168.1.50", SecurityValidator.validateRestUrl("https://192.168.1.50/").getOrNull())
    assertTrue(SecurityValidator.validateRestUrl("http://10.0.2.2:8000").isSuccess)
    assertTrue(SecurityValidator.validateRestUrl("ftp://192.168.1.50").isFailure)
  }

  @Test
  fun `normalizeSha256Pin handles colon hex and sha256 base64 pins`() {
    val hex = "00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF"
    val normalized = SecurityValidator.normalizeSha256Pin(hex)
    assertNotNull(normalized)
    assertTrue(normalized!!.startsWith("sha256/"))
    assertEquals(normalized, SecurityValidator.normalizeSha256Pin(normalized))

    assertNull(SecurityValidator.normalizeSha256Pin("not-a-valid-pin"))
  }

  @Test
  fun `SecuritySettings never stores an MQTT password property`() {
    val names = SecuritySettings::class.java.declaredFields.map { it.name.lowercase() }
    assertFalse(names.any { it.contains("password") || it.contains("passwd") || it.contains("secret") })
  }
}
