package app.pods.data

import android.content.Context
import android.content.SharedPreferences
import app.pods.aap.NoiseMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PopupStyle { IPHONE, FAST_PAIR }

data class AppSettings(
    val deviceAddress: String? = null,
    val deviceName: String? = null,
    val onboarded: Boolean = false,
    val popupEnabled: Boolean = true,
    val popupStyle: PopupStyle = PopupStyle.IPHONE,
    val earDetection: Boolean = true,
    val resumeOnInsert: Boolean = true,
    val conversationDucking: Boolean = true,
    val liveUpdate: Boolean = false,
    val fingerprint: String? = null,
    /** Modes that press-and-hold, the tile, widget and notification switch between. */
    val cycleModes: Set<NoiseMode> = setOf(NoiseMode.NOISE_CANCELLATION, NoiseMode.ADAPTIVE, NoiseMode.TRANSPARENCY),
)

/** Settings and small persisted values the logic depends on; [Prefs] on device, in memory in tests. */
interface SettingsStore {
    val settings: StateFlow<AppSettings>
    val current: AppSettings get() = settings.value
    fun update(block: (AppSettings) -> AppSettings)
    var snapshot: String?
    var irk: ByteArray?
    var encKey: ByteArray?
}

/** Plain SharedPreferences exposed as a StateFlow: no extra dependency, synchronous reads for widgets. */
class Prefs(context: Context) : SettingsStore {
    private val sp: SharedPreferences = context.getSharedPreferences("pods", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    override fun update(block: (AppSettings) -> AppSettings) {
        val next = block(_settings.value)
        if (next == _settings.value) return
        sp.edit().apply {
            putString(K_ADDR, next.deviceAddress)
            putString(K_NAME, next.deviceName)
            putBoolean(K_ONBOARDED, next.onboarded)
            putBoolean(K_POPUP, next.popupEnabled)
            putString(K_STYLE, next.popupStyle.name)
            putBoolean(K_EAR, next.earDetection)
            putBoolean(K_RESUME, next.resumeOnInsert)
            putBoolean(K_DUCK, next.conversationDucking)
            putBoolean(K_LIVE, next.liveUpdate)
            putString(K_FP, next.fingerprint)
            putInt(K_CYCLE, NoiseMode.maskOf(next.cycleModes))
        }.apply()
        _settings.value = next
    }

    private fun read() = AppSettings(
        deviceAddress = sp.getString(K_ADDR, null),
        deviceName = sp.getString(K_NAME, null),
        onboarded = sp.getBoolean(K_ONBOARDED, false),
        popupEnabled = sp.getBoolean(K_POPUP, true),
        popupStyle = enumOr(sp.getString(K_STYLE, null), PopupStyle.IPHONE),
        earDetection = sp.getBoolean(K_EAR, true),
        resumeOnInsert = sp.getBoolean(K_RESUME, true),
        conversationDucking = sp.getBoolean(K_DUCK, true),
        liveUpdate = sp.getBoolean(K_LIVE, false),
        fingerprint = sp.getString(K_FP, null),
        cycleModes = NoiseMode.cycleFromMask(sp.getInt(K_CYCLE, 0x0E)).takeIf { it.size >= 2 } ?: AppSettings().cycleModes,
    )

    /** Last known battery, so widgets show something sensible after the process restarts. Format: "l,r,c,flags,time". */
    override var snapshot: String?
        get() = sp.getString(K_SNAPSHOT, null)
        set(v) = sp.edit().putString(K_SNAPSHOT, v).apply()

    /** AirPods proximity keys (from AAP), used to recognise and decrypt their BLE adverts while disconnected. */
    override var irk: ByteArray?
        get() = sp.getString(K_IRK, null)?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
        set(v) = sp.edit().putString(K_IRK, v?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }).apply()
    override var encKey: ByteArray?
        get() = sp.getString(K_ENC, null)?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
        set(v) = sp.edit().putString(K_ENC, v?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }).apply()

    private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
        runCatching { enumValueOf<E>(name!!) }.getOrDefault(fallback)

    private companion object {
        const val K_ADDR = "device_address"
        const val K_NAME = "device_name"
        const val K_ONBOARDED = "onboarded"
        const val K_POPUP = "popup_enabled"
        const val K_STYLE = "popup_style"
        const val K_EAR = "ear_detection"
        const val K_RESUME = "resume_on_insert"
        const val K_DUCK = "conversation_ducking"
        const val K_LIVE = "live_update"
        const val K_FP = "fingerprint"
        const val K_SNAPSHOT = "battery_snapshot"
        const val K_CYCLE = "cycle_modes"
        const val K_IRK = "proximity_irk"
        const val K_ENC = "proximity_enc"
    }
}
