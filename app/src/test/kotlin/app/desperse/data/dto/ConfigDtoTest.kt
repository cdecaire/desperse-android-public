package app.desperse.data.dto

import app.desperse.core.network.ErrorEnvelope
import app.desperse.data.dto.response.ConfigEnvelope
import app.desperse.data.repository.PlatformConfig
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigDtoTest {
    // Mirrors NetworkModule's Json settings.
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        explicitNulls = false
    }

    @Test
    fun decodesConfigWithClosing() {
        val body = """
            {"success":true,"data":{"flags":{"wallet_enabled":true,"collect_enabled":false,
            "editions_enabled":false,"tipping_enabled":false,"realtime_enabled":true,
            "create_post_enabled":false},
            "closing":{"active":true,"title":"Desperse is closing","message":"Read-only.",
            "read_only_since":"2027-01-05","export_until":"2028-01-05",
            "info_url":"https://desperse.com/closing","export_url":"https://desperse.com/export-wallet"}}}
        """.trimIndent()
        val data = json.decodeFromString<ConfigEnvelope>(body).data!!
        assertTrue(data.closing!!.active)
        assertEquals("Desperse is closing", data.closing!!.title)
        assertEquals("https://desperse.com/export-wallet", data.closing!!.exportUrl)
        assertEquals("2028-01-05", data.closing!!.exportUntil)
        assertFalse(data.flags.collectEnabled)
        assertTrue(data.flags.walletEnabled)

        val config = PlatformConfig(data.flags, data.closing)
        assertTrue(config.isClosing)
        assertFalse(config.canCreatePost)
        assertFalse(config.canCollect)
        assertFalse(config.canTip)
    }

    @Test
    fun decodesConfigWithoutClosing() {
        val body = """{"success":true,"data":{"flags":{"collect_enabled":false}}}"""
        val data = json.decodeFromString<ConfigEnvelope>(body).data!!
        assertNull(data.closing)
        assertFalse(data.flags.collectEnabled)
        assertTrue(data.flags.tippingEnabled) // missing flags default to enabled

        val config = PlatformConfig(data.flags, data.closing)
        assertFalse(config.isClosing)
        assertTrue(config.canTip)
        assertFalse(config.canCollect)
    }

    @Test
    fun decodesEmptyAndPartialClosing() {
        val data = json.decodeFromString<ConfigEnvelope>(
            """{"success":true,"data":{"closing":{"title":"x"}}}"""
        ).data!!
        assertNotNull(data.closing)
        assertFalse(data.closing!!.active)
        assertFalse(PlatformConfig(data.flags, data.closing).isClosing)
    }

    @Test
    fun platformClosingErrorKeepsServerMessage() {
        val body = """{"success":false,"error":{"code":"platform_closing","message":"Desperse is read-only."}}"""
        val env = json.decodeFromString<ErrorEnvelope>(body)
        assertEquals("Desperse is read-only.", env.error!!.message)
    }
}
