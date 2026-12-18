package app.desperse.data.dto.response

import kotlinx.serialization.Serializable

/**
 * Envelope for GET /api/v1/config. Lenient on purpose: requestId is optional so a
 * missing field never prevents the closing notice from being decoded.
 */
@Serializable
data class ConfigEnvelope(
    val success: Boolean = false,
    val data: ConfigResult? = null,
    val requestId: String? = null
)

@Serializable
data class ConfigResult(
    val flags: FeatureFlags = FeatureFlags(),
    val closing: ClosingInfo? = null
)

/** Feature flags. Everything defaults to enabled so a missing flag never disables a feature. */
@Serializable
data class FeatureFlags(
    @kotlinx.serialization.SerialName("wallet_enabled") val walletEnabled: Boolean = true,
    @kotlinx.serialization.SerialName("collect_enabled") val collectEnabled: Boolean = true,
    @kotlinx.serialization.SerialName("editions_enabled") val editionsEnabled: Boolean = true,
    @kotlinx.serialization.SerialName("tipping_enabled") val tippingEnabled: Boolean = true,
    @kotlinx.serialization.SerialName("realtime_enabled") val realtimeEnabled: Boolean = true,
    @kotlinx.serialization.SerialName("create_post_enabled") val createPostEnabled: Boolean = true
)

/** Platform-closing notice. All fields optional; `active` defaults to false. */
@Serializable
data class ClosingInfo(
    val active: Boolean = false,
    val title: String? = null,
    val message: String? = null,
    @kotlinx.serialization.SerialName("read_only_since") val readOnlySince: String? = null,
    @kotlinx.serialization.SerialName("export_until") val exportUntil: String? = null,
    @kotlinx.serialization.SerialName("info_url") val infoUrl: String? = null,
    @kotlinx.serialization.SerialName("export_url") val exportUrl: String? = null
)
