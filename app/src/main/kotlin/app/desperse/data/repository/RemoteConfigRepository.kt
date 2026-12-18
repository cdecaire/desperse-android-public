package app.desperse.data.repository

import android.util.Log
import app.desperse.core.network.DesperseApi
import app.desperse.data.dto.response.ClosingInfo
import app.desperse.data.dto.response.FeatureFlags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Effective platform configuration. Defaults = everything enabled, closing inactive.
 * The `can*` helpers fold the closing state into the flags: while the platform is
 * closing (read-only) every write entry point is treated as disabled.
 */
data class PlatformConfig(
    val flags: FeatureFlags = FeatureFlags(),
    val closing: ClosingInfo? = null
) {
    val isClosing: Boolean get() = closing?.active == true
    val canCreatePost: Boolean get() = !isClosing && flags.createPostEnabled
    val canCollect: Boolean get() = !isClosing && flags.collectEnabled
    val canBuyEdition: Boolean get() = !isClosing && flags.editionsEnabled
    val canTip: Boolean get() = !isClosing && flags.tippingEnabled
    val canMessage: Boolean get() = !isClosing
}

/**
 * Fetches GET /api/v1/config. Failures are ignored and the last known (or default) config is kept.
 */
@Singleton
class RemoteConfigRepository @Inject constructor(
    private val api: DesperseApi
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _config = MutableStateFlow(PlatformConfig())
    val config: StateFlow<PlatformConfig> = _config.asStateFlow()

    /** Closing banner dismissed for this process lifetime ("per session"). */
    private val _closingBannerDismissed = MutableStateFlow(false)
    val closingBannerDismissed: StateFlow<Boolean> = _closingBannerDismissed.asStateFlow()

    fun dismissClosingBanner() {
        _closingBannerDismissed.value = true
    }

    /** Fire-and-forget refresh; safe to call on app start and on resume. */
    fun refresh() {
        scope.launch { fetch() }
    }

    suspend fun fetch() {
        try {
            val response = api.getConfig()
            val data = response.body()?.takeIf { response.isSuccessful && it.success }?.data
            if (data != null) {
                _config.value = PlatformConfig(flags = data.flags, closing = data.closing)
            }
        } catch (e: Exception) {
            Log.w("RemoteConfigRepository", "Config fetch failed, keeping defaults: ${e.message}")
        }
    }
}
