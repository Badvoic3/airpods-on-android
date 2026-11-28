package app.pods.state

import app.pods.aap.AapMessage
import app.pods.aap.Component
import app.pods.aap.ControlCommand
import app.pods.aap.NoiseMode
import app.pods.aap.PodsModel
import app.pods.aap.ProximityAdvert
import app.pods.aap.toHex
import app.pods.data.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Single source of truth. Everything (app, popup, widgets, tile, notification) renders [state]. */
class PodsRepository(
    private val prefs: SettingsStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val logcat: (String) -> Unit = { android.util.Log.i("Pods", it) },
) {

    private val _state = MutableStateFlow(initial())
    val state: StateFlow<PodsState> = _state.asStateFlow()

    /** Small ring buffer for the debug screen. */
    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private var lastAdvertAt = 0L

    private fun initial(): PodsState {
        val s = prefs.current
        return PodsState(
            link = if (s.deviceAddress == null) Link.NOT_SET_UP else Link.AWAY,
            name = s.deviceName ?: "AirPods",
            battery = decodeSnapshot(prefs.snapshot),
        )
    }

    fun onDeviceChosen(name: String) = _state.update { it.copy(name = name, link = Link.AWAY) }

    fun setLink(link: Link) {
        if (_state.value.link != link) log("Link: $link")
        _state.update { if (link != Link.CONNECTED) it.copy(link = link, aapReady = false) else it.copy(link = link) }
    }

    fun setCapability(c: Capability) = _state.update { it.copy(capability = c) }

    fun setAapReady(ready: Boolean) = _state.update { s ->
        // Cached readings may say "charging" from when the buds were last in the case; don't show that as live.
        val b = s.battery
        val battery = if (ready && b.source != BatterySource.EXACT) {
            b.copy(left = b.left?.copy(charging = false), right = b.right?.copy(charging = false))
        } else b
        s.copy(aapReady = ready, battery = battery)
    }

    fun onAap(msg: AapMessage) {
        when (msg) {
            is AapMessage.Battery -> _state.update { s ->
                fun lvl(c: Component) = msg[c]?.takeIf { it.available }?.let { Level(it.percent, it.charging) }
                val b = Battery(
                    left = lvl(Component.LEFT) ?: s.battery.left.takeIf { msg[Component.LEFT] == null },
                    right = lvl(Component.RIGHT) ?: s.battery.right.takeIf { msg[Component.RIGHT] == null },
                    // When both buds leave the case it reports "disconnected"; keep the last known level like iOS.
                    case = lvl(Component.CASE) ?: s.battery.case?.copy(charging = false),
                    source = BatterySource.EXACT,
                    updatedAt = now(),
                )
                s.copy(battery = b)
            }
            is AapMessage.EarDetection -> {
                log("Ear state: ${msg.primary} / ${msg.secondary}")
                _state.update { it.copy(primaryEar = msg.primary, secondaryEar = msg.secondary) }
            }
            is AapMessage.Control -> _state.update { s ->
                val mode = if (msg.command == ControlCommand.LISTENING_MODE) NoiseMode.of(msg.value) else s.noiseMode
                s.copy(controls = s.controls + (msg.id to msg.value), noiseMode = mode ?: s.noiseMode)
            }
            is AapMessage.Metadata -> _state.update { s ->
                val model = PodsModel.ofModelNumber(msg.modelNumber).takeIf { it != PodsModel.UNKNOWN } ?: s.model
                s.copy(
                    name = msg.name ?: s.name,
                    model = model,
                    firmware = msg.strings.firstOrNull { it.matches(Regex("""\d+[A-Z]\d+[a-z]?""")) } ?: s.firmware,
                )
            }
            else -> Unit
        }
    }

    /** Optimistic update so taps feel instant; the AirPods' echo confirms or corrects it. */
    fun optimisticControl(command: ControlCommand, value: Int) = onAap(AapMessage.Control(command.id, intArrayOf(value)))

    fun onAdvert(a: ProximityAdvert) {
        val t = now()
        log("Advert: model=%04X L=${a.left} R=${a.right} case=${a.case} lid=${if (a.lidOpen) "open" else "closed"}#${a.lidCounter} inEar=${a.leftInEar}/${a.rightInEar}".format(a.modelCode))
        lastAdvertAt = t
        _state.update { s ->
            val model = if (a.model != PodsModel.UNKNOWN) a.model else s.model
            // Exact numbers from a live AAP link always win over 10% steps from adverts.
            val battery = if (s.aapReady) s.battery else Battery(
                left = a.left?.let { Level(it, a.leftCharging) },
                right = a.right?.let { Level(it, a.rightCharging) },
                case = a.case?.let { Level(it, a.caseCharging) } ?: s.battery.case,
                source = BatterySource.NEARBY,
                updatedAt = t,
            )
            val link = when (s.link) {
                Link.AWAY -> Link.NEARBY
                else -> s.link
            }
            s.copy(model = model, battery = battery, nearbyInEar = a.anyInEar, link = link)
        }
    }

    /** Battery from decrypted adverts (10%-free, exact values) while the AirPods aren't connected to us. */
    fun onNearbyBattery(a: app.pods.aap.BatteryReading?, b: app.pods.aap.BatteryReading?, case: app.pods.aap.BatteryReading?) {
        lastAdvertAt = now()
        _state.update { s ->
            if (s.aapReady) return@update s
            fun lvl(r: app.pods.aap.BatteryReading?) = r?.let { Level(it.percent, it.charging) }
            s.copy(
                battery = Battery(lvl(a) ?: s.battery.left, lvl(b) ?: s.battery.right, lvl(case) ?: s.battery.case, BatterySource.NEARBY, lastAdvertAt),
                link = if (s.link == Link.AWAY) Link.NEARBY else s.link,
            )
        }
    }

    /** Called periodically by consumers; flips NEARBY back to AWAY when adverts stop. */
    fun expireNearby(maxAgeMs: Long = 5 * 60_000L) {
        if (now() - lastAdvertAt > maxAgeMs) {
            _state.update { if (it.link == Link.NEARBY) it.copy(link = Link.AWAY, nearbyInEar = false) else it }
        }
    }

    fun lastAdvertAgeMs(): Long = if (lastAdvertAt == 0L) Long.MAX_VALUE else now() - lastAdvertAt

    fun log(direction: String, bytes: ByteArray) = log("$direction ${bytes.toHex()}")

    /** Monotonic count of log lines ever written (the buffer itself only keeps the last 200). */
    @Volatile var logTotal = 0L; private set

    /** Lines logged after [sinceTotal] (as far back as the buffer still holds). */
    fun logsSince(sinceTotal: Long): List<String> {
        val buf = _log.value
        val n = (logTotal - sinceTotal).coerceIn(0, buf.size.toLong()).toInt()
        return buf.takeLast(n)
    }

    @Synchronized
    fun log(line: String) {
        logcat(line)
        logTotal++
        _log.update { (it + "${time()}  $line").takeLast(200) }
    }

    fun persistSnapshot() {
        val b = _state.value.battery
        if (b.isEmpty) return
        fun enc(l: Level?) = l?.let { "${it.percent}${if (it.charging) "c" else ""}" } ?: "-"
        prefs.snapshot = listOf(enc(b.left), enc(b.right), enc(b.case), b.updatedAt.toString()).joinToString(",")
    }

    private fun decodeSnapshot(s: String?): Battery {
        val p = s?.split(",") ?: return Battery()
        if (p.size != 4) return Battery()
        fun dec(v: String): Level? {
            if (v == "-") return null
            val pct = v.trimEnd('c').toIntOrNull() ?: return null
            return Level(pct, v.endsWith("c"))
        }
        return Battery(dec(p[0]), dec(p[1]), dec(p[2]), BatterySource.CACHED, p[3].toLongOrNull() ?: 0L)
    }

    private fun time() = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date())
}
