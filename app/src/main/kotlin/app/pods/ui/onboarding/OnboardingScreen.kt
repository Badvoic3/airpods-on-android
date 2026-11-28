package app.pods.ui.onboarding

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.pods.app
import app.pods.presence.BleScanner
import app.pods.presence.CompanionPresence
import app.pods.service.PodsService
import app.pods.ui.components.NavRow
import app.pods.ui.components.PodsArt
import app.pods.ui.components.SettingsGroup
import app.pods.ui.theme.Space
import java.util.concurrent.Executor

private enum class Step { WELCOME, PERMISSIONS, CHOOSE, POPUP }

@Composable
fun OnboardingScreen() {
    var step by remember { mutableStateOf(Step.WELCOME) }
    AnimatedContent(step, label = "onboarding") { s ->
        when (s) {
            Step.WELCOME -> Page(
                title = "AirPods, at home on Android",
                body = "See battery when you open the case, pause when you take one out, change noise control, and switch from your iPhone or Mac without re-pairing.",
                primary = "Get Started", onPrimary = { step = Step.PERMISSIONS },
            ) { PodsArt(Modifier.fillMaxWidth(0.8f)) }
            Step.PERMISSIONS -> PermissionsPage { step = Step.CHOOSE }
            Step.CHOOSE -> ChoosePage { step = Step.POPUP }
            Step.POPUP -> PopupPage()
        }
    }
}

@Composable
private fun Page(
    title: String,
    body: String,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String? = null,
    onSecondary: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = Space.xl, vertical = Space.xl),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            content()
            Spacer(Modifier.height(Space.xxl))
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Space.m))
            Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Button(onClick = onPrimary, enabled = primaryEnabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(primary) }
        if (secondary != null && onSecondary != null) {
            TextButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth()) { Text(secondary) }
        }
    }
}

private val PERMISSIONS = arrayOf(
    Manifest.permission.BLUETOOTH_CONNECT,
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.POST_NOTIFICATIONS,
)

private fun Context.has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

@Composable
private fun PermissionsPage(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (ctx.has(Manifest.permission.BLUETOOTH_CONNECT) && ctx.has(Manifest.permission.BLUETOOTH_SCAN)) onDone() else denied = true
        res.size
    }
    LaunchedEffect(Unit) { if (PERMISSIONS.all { ctx.has(it) }) onDone() }
    Page(
        title = "Allow Nearby Devices",
        body = if (denied) "Pods needs Nearby devices to talk to your AirPods. You can allow it in Settings → Apps → Pods → Permissions."
        else "Nearby devices lets Pods connect to your AirPods and read their battery. Notifications show battery while connected. Pods never uses your location.",
        primary = if (denied) "Open Settings" else "Continue",
        onPrimary = {
            if (denied) ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            else launcher.launch(PERMISSIONS)
        },
    )
}

@SuppressLint("MissingPermission")
@Composable
private fun ChoosePage(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.app
    var devices by remember { mutableStateOf(app.audioLink.bondedAirPods()) }
    var pending by remember { mutableStateOf<BluetoothDevice?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current

    // Pick up AirPods paired while the user was in Bluetooth settings.
    LaunchedEffect(refresh) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { devices = app.audioLink.bondedAirPods() }
    }

    fun finish(d: BluetoothDevice) {
        app.prefs.update { it.copy(deviceAddress = d.address, deviceName = d.name ?: "AirPods", fingerprint = null) }
        app.repository.onDeviceChosen(d.name ?: "AirPods")
        CompanionPresence.observe(ctx)
        BleScanner.refresh(ctx)
        if (app.audioLink.isAudioConnected(d)) PodsService.start(ctx, PodsService.ACTION_LINK_UP)
        onDone()
    }

    val cdmLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        pending?.let { finish(it) } // Even if the user declines the system dialog, basic features still work.
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(vertical = Space.xl),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                "Choose your AirPods", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = Space.xl),
            )
            Spacer(Modifier.height(Space.s))
            Text(
                if (devices.isEmpty()) "Pair them in Bluetooth settings first. With the AirPods in their case and the lid open, double-tap the front of the case (or hold the setup button on older cases) until the light flashes white."
                else "Pick the AirPods you want to use with this phone.",
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Space.xl),
            )
            if (devices.isNotEmpty()) {
                SettingsGroup {
                    devices.forEach { d ->
                        NavRow(d.name ?: d.address, subtitle = "Paired") {
                            pending = d
                            associate(ctx, d, onSender = { cdmLauncher.launch(IntentSenderRequest.Builder(it).build()) }, onAlready = { finish(d) })
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = Space.xl)) {
            OutlinedButton(
                onClick = { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); refresh++ },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("Open Bluetooth Settings") }
        }
    }
}

/** CompanionDeviceManager association: lets the system wake us on connect, no background scanning needed. */
@SuppressLint("MissingPermission")
private fun associate(ctx: Context, d: BluetoothDevice, onSender: (IntentSender) -> Unit, onAlready: () -> Unit) {
    val cdm = ctx.getSystemService(CompanionDeviceManager::class.java)
    if (cdm == null) { onAlready(); return }
    if (cdm.myAssociations.any { it.deviceMacAddress?.toString().equals(d.address, true) }) { onAlready(); return }
    val request = AssociationRequest.Builder()
        .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(d.address).build())
        .setSingleDevice(true)
        .build()
    val callback = object : CompanionDeviceManager.Callback() {
        override fun onAssociationPending(intentSender: IntentSender) = onSender(intentSender)
        override fun onAssociationCreated(associationInfo: AssociationInfo) = onAlready()
        override fun onFailure(error: CharSequence?) = onAlready()
    }
    val executor = Executor { ctx.mainExecutor.execute(it) }
    runCatching { cdm.associate(request, executor, callback) }.onFailure { onAlready() }
}

@Composable
private fun PopupPage() {
    val ctx = LocalContext.current
    val app = ctx.app
    var granted by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { granted = Settings.canDrawOverlays(ctx) }
    }
    val finish = { app.prefs.update { it.copy(onboarded = true) } }
    Page(
        title = "Battery popup",
        body = if (granted) "All set. Open your AirPods case near your phone to see it."
        else "To show battery over any app when you open the case, allow Display over other apps. Without it, you'll get a notification instead.",
        primary = if (granted) "Done" else "Allow",
        onPrimary = {
            if (granted) finish()
            else ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
        },
        secondary = if (granted) null else "Not now",
        onSecondary = finish,
    ) { PodsArt(Modifier.fillMaxWidth(0.7f)) }
}
