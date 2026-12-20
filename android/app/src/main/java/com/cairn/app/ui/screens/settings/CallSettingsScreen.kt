package com.cairn.app.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.os.Build
import com.cairn.app.BuildConfig
import com.cairn.app.ui.components.CairnMark
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.CallWallpaper
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.imeAwareInsets
import com.cairn.app.worker.ArchiveSync
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class CallSettingsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun showMessage(text: String) { _message.value = text }
    fun clearMessage() { _message.value = null }

    private fun set(block: suspend () -> Unit) = viewModelScope.launch { block() }

    fun setAutoRecordCalls(on: Boolean) = set { preferencesRepository.setAutoRecordCalls(on) }
    fun setNoiseSuppression(on: Boolean) = set { preferencesRepository.setNoiseSuppression(on) }
    fun setWhatsappEnhancement(on: Boolean) = set { preferencesRepository.setWhatsappEnhancement(on) }
    fun setFlashCall(on: Boolean) = set { preferencesRepository.setFlashCall(on) }
    fun setUnknownIdentification(on: Boolean) = set { preferencesRepository.setUnknownIdentification(on) }
    fun setBlockedNumbers(numbers: Set<String>) = set { preferencesRepository.setBlockedNumbers(numbers) }
    fun setSimSelectionMode(mode: String) = set { preferencesRepository.setSimSelectionMode(mode) }
    fun setCallerIdDisplay(value: String) = set { preferencesRepository.setCallerIdDisplay(value) }
    fun setVibrateOnCall(on: Boolean) = set { preferencesRepository.setVibrateOnCall(on) }
    fun setStartRoute(route: String) = set { preferencesRepository.setStartRoute(route) }
    fun setGroupRepeatedCalls(on: Boolean) =
        set { preferencesRepository.setGroupRepeatedCalls(on) }
    fun setShowPhoneIcon(context: Context, on: Boolean) = set {
        preferencesRepository.setShowPhoneIcon(on)
        com.cairn.app.LauncherIcons.sync(
            context,
            preferencesRepository.current().accentColorArgb,
            on
        )
    }

    fun importWallpaper(context: Context, uri: Uri) {
        viewModelScope.launch {
            val imported = runCatching { CallWallpaper.import(context, uri) }.getOrNull()
            if (imported == null) {
                _message.value = "Couldn't import that file. Try another image or video."
            } else {
                preferencesRepository.setCallWallpaper(imported.first, imported.second)
                _message.value = if (imported.second) {
                    "Video call wallpaper set — it loops, muted, behind your calls."
                } else {
                    "Call wallpaper set."
                }
            }
        }
    }

    fun clearWallpaper(context: Context) {
        viewModelScope.launch {
            runCatching { CallWallpaper.clear(context) }
            preferencesRepository.setCallWallpaper(null, false)
            _message.value = "Call wallpaper cleared."
        }
    }
}

/**
 * Call Settings (from Recents), mirroring the stock dialer's screen but
 * honest about what Android/carriers actually allow: real toggles where
 * Cairn controls the behavior, system-settings links where the OS does,
 * and plain explanations where neither can promise it.
 */
@Composable
fun CallSettingsScreen(
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit = {},
    onOpenSecurity: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    viewModel: CallSettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = CairnPreferences())
    val message by viewModel.message.collectAsStateWithLifecycle()

    var isDefaultDialer by remember { mutableStateOf(CallActions.isDefaultDialer(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultDialer = CallActions.isDefaultDialer(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = CallActions.isDefaultDialer(context)
        if (isDefaultDialer) ArchiveSync.enqueueSyncNow(context)
    }

    // Full-screen incoming-call intent (API 34+ can revoke it for
    // non-calling apps; as the default dialer Cairn should keep it, but
    // check honestly and deep-link to the system toggle if not).
    var canUseFullScreenIntent by remember { mutableStateOf(true) }
    fun refreshFullScreenIntent() {
        canUseFullScreenIntent = if (Build.VERSION.SDK_INT >= 34) {
            context.getSystemService(NotificationManager::class.java)
                ?.canUseFullScreenIntent() ?: true
        } else {
            true
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshFullScreenIntent()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Incoming-call alert health: notification permission + channel.
    // A ringing call with notifications off/blocked is invisible, so
    // surface it here with a fix instead of failing silently.
    var incomingAlertsOk by remember { mutableStateOf(true) }
    fun refreshIncomingAlerts() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val permissionOk = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        val channelOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = manager?.getNotificationChannel(
                com.cairn.app.telephony.CairnInCallService.CHANNEL_INCOMING
            )
            channel == null ||
                channel.importance != NotificationManager.IMPORTANCE_NONE
        } else {
            true
        }
        incomingAlertsOk = permissionOk &&
            (manager?.areNotificationsEnabled() ?: true) && channelOk
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshIncomingAlerts()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshIncomingAlerts() }

    val wallpaperLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importWallpaper(context, uri) }

    val ringtoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            when {
                picked == null -> viewModel.showMessage("Silent ringtone selected in the picker — nothing changed.")
                Settings.System.canWrite(context) -> {
                    runCatching {
                        RingtoneManager.setActualDefaultRingtoneUri(
                            context, RingtoneManager.TYPE_RINGTONE, picked
                        )
                    }.onSuccess { viewModel.showMessage("Default ringtone updated.") }
                        .onFailure { viewModel.showMessage("Android refused the ringtone change.") }
                }
                else -> {
                    viewModel.showMessage(
                        "Android needs \"Modify system settings\" permission before Cairn " +
                            "can set the ringtone. Grant it, then pick again."
                    )
                    openIntent(
                        context,
                        Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                    ) { viewModel.showMessage(it) }
                }
            }
        }
    }

    // RECORD_AUDIO is asked contextually when auto-record is switched on,
    // never in onboarding. Denied = toggle stays off, with a message.
    val recordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setAutoRecordCalls(true)
            viewModel.showMessage(
                "Auto-record on. Calls record from when they connect; " +
                    "find recordings in each call's detail page."
            )
        } else {
            viewModel.showMessage(
                "Microphone permission denied — auto-record stays off. " +
                    "You can still tap Record during a call to be asked again."
            )
        }
    }
    fun setAutoRecord(on: Boolean) {
        when {
            !on -> viewModel.setAutoRecordCalls(false)
            com.cairn.app.telephony.CallRecorder.hasPermission(context) ->
                viewModel.setAutoRecordCalls(true)
            else -> recordPermissionLauncher.launch(
                android.Manifest.permission.RECORD_AUDIO
            )
        }
    }

    var startRoutePickerOpen by remember { mutableStateOf(false) }
    var simPickerOpen by remember { mutableStateOf(false) }
    var callerIdPickerOpen by remember { mutableStateOf(false) }
    var forwardingCode by remember { mutableStateOf<Pair<String, String>?>(null) } // code prefix to label

    fun openSystem(intent: Intent) = openIntent(context, intent) { viewModel.showMessage(it) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(imeAwareInsets(WindowInsets.navigationBars))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Call Settings",
            subtitle = "Recording, SIMs, sounds and the call screen.",
            onBack = onBack
        )

        if (message != null) {
            Spacer(Modifier.height(16.dp))
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(24.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    Text(
                        message!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = viewModel::clearMessage) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss")
                    }
                }
            }
        }

        SettingsSection("General") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.Home,
                    title = "Open Cairn to",
                    subtitle = "The screen Cairn shows when it opens",
                    value = when (preferences.startRoute) {
                        "contacts" -> "Contacts"
                        "home" -> "Home"
                        "dialpad" -> "Dialpad"
                        else -> "Recents"
                    }
                ) { startRoutePickerOpen = true }
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Default.History,
                    title = "Group repeated calls",
                    subtitle = if (preferences.groupRepeatedCalls) {
                        "On — one row per number, direction and day, with a count"
                    } else {
                        "Off — every call listed separately"
                    },
                    checked = preferences.groupRepeatedCalls,
                    onCheckedChange = viewModel::setGroupRepeatedCalls,
                    explanation = "Repeated calls catalog into one row per " +
                        "number, direction and day — incoming ×10 stays ×10 " +
                        "when you call back; your outgoing call is its own " +
                        "row. Tap a row for that number's insights. Turn " +
                        "this off to list each call on its own line."
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Default.PhoneAndroid,
                    title = "Phone icon on home screen",
                    subtitle = if (preferences.showPhoneIcon) {
                        "On — separate Phone entry beside Cairn"
                    } else {
                        "Off — only the Cairn icon"
                    },
                    checked = preferences.showPhoneIcon,
                    onCheckedChange = { on ->
                        viewModel.setShowPhoneIcon(context, on)
                    },
                    explanation = "Cairn is one package with two home-screen " +
                        "entries: Cairn for contacts and your archive, and " +
                        "Phone for the dialer (Recents with the dialpad), " +
                        "ready for your home button or dock. Turn this off " +
                        "to hide the Phone entry; Cairn stays your phone app."
                )
            }
        }

        SettingsSection("Calls") {
            CairnCard {
                SettingsToggleRow(
                    icon = Icons.Default.RecordVoiceOver,
                    title = "Auto-record Calls",
                    subtitle = if (preferences.autoRecordCalls) {
                        "On — records when a call connects"
                    } else {
                        "Off — or tap Record during a call"
                    },
                    checked = preferences.autoRecordCalls,
                    onCheckedChange = ::setAutoRecord,
                    explanation = "Real recording, honest limits. Android gives no app " +
                        "a direct tap on the cellular audio stream, so Cairn records " +
                        "through the voice-communication path (microphone fallback). " +
                        "Your side is clear; the other side may be quiet — " +
                        "speakerphone helps a lot — and results vary by phone and " +
                        "carrier. Recordings are saved privately in Cairn and listed " +
                        "in each call's detail page, where you can play, share, or " +
                        "delete them.\n\n" +
                        "Consent: recording laws differ by place, and some require " +
                        "everyone on the call to agree. Check your local rules and " +
                        "tell the other person where required — you are responsible " +
                        "for how you use recordings.\n\n" +
                        "Why not like Truecaller? Apps that record on modern Android " +
                        "use this same microphone path, system/privileged placement, " +
                        "or an accessibility service. Cairn deliberately does not " +
                        "use an accessibility service: it would trigger Android's " +
                        "restricted-settings flow for sideloaded builds and is a " +
                        "lot of trust to ask for. If that trade-off ever becomes " +
                        "worth it, it will be an explicit opt-in, never a surprise."
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Default.GraphicEq,
                    title = "Call Noise Suppression",
                    subtitle = if (preferences.noiseSuppression) "On" else "Off",
                    checked = preferences.noiseSuppression,
                    onCheckedChange = viewModel::setNoiseSuppression,
                    explanation = "Asks Android's audio system to suppress background noise " +
                        "on calls Cairn handles. The actual processing is done by your " +
                        "phone's chipset and carrier, so results vary by device."
                )
                SettingsNavRow(
                    icon = Icons.Default.VolumeUp,
                    title = "System sound settings",
                    subtitle = "Device-level audio and call sound options"
                ) { openSystem(Intent(Settings.ACTION_SOUND_SETTINGS)) }
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Default.Chat,
                    title = "WhatsApp Enhancement",
                    subtitle = "WhatsApp buttons on the dialpad and contacts",
                    checked = preferences.whatsappEnhancement,
                    onCheckedChange = viewModel::setWhatsappEnhancement,
                    explanation = "Shows WhatsApp call/chat shortcuts when WhatsApp is " +
                        "installed. Cairn just opens WhatsApp — it never reads your chats."
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Default.FlashOn,
                    title = "Flash Call",
                    subtitle = "Blink the flashlight on incoming calls",
                    checked = preferences.flashCall,
                    onCheckedChange = viewModel::setFlashCall,
                    explanation = "The torch blinks while a call is ringing, then stops " +
                        "when you answer or decline. Handy in silent mode; uses a " +
                        "little extra battery while ringing."
                )
            }
        }

        SettingsSection("Blocking & identification") {
            BlockedNumbersCard(
                blockedNumbers = preferences.blockedNumbers,
                onChange = viewModel::setBlockedNumbers,
                onOpenSystemBlocked = {
                    val telecom = context.getSystemService(TelecomManager::class.java)
                    val intent = telecom?.createManageBlockedNumbersIntent()
                    if (intent != null) {
                        openSystem(intent)
                    } else {
                        viewModel.showMessage("Android's blocked list isn't available on this device.")
                    }
                }
            )
            Spacer(Modifier.height(12.dp))
            CairnCard {
                SettingsToggleRow(
                    icon = Icons.Default.PersonSearch,
                    title = "Unknown Numbers Identification",
                    subtitle = "Identify callers from your Cairn archive",
                    checked = preferences.unknownIdentification,
                    onCheckedChange = viewModel::setUnknownIdentification,
                    explanation = "When a number isn't in your contacts, Cairn checks its " +
                        "own archive — past calls, names you've seen, notes and tags — " +
                        "and shows what it knows on the call screen. This is local " +
                        "only: Cairn has no spam database and sends nothing anywhere, " +
                        "so a number you've never interacted with stays unknown."
                )
            }
        }

        SettingsSection("SIM & network") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.SimCard,
                    title = "SIM selection",
                    subtitle = "Which SIM places your calls",
                    value = when (preferences.simSelectionMode) {
                        "sim1" -> "SIM 1"
                        "sim2" -> "SIM 2"
                        else -> "Ask"
                    }
                ) { simPickerOpen = true }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.CellTower,
                    title = "SIM & Network Settings",
                    subtitle = "Mobile data, network mode and SIM cards (system)"
                ) {
                    openSystem(Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS))
                }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Tune,
                    title = "Wireless & networks",
                    subtitle = "Airplane mode, VPN, private DNS (system)"
                ) { openSystem(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            }
            SettingsNote(
                "Per-contact SIM preferences can be set from a contact; they win " +
                    "over the choice above. On a single-SIM phone this setting has no effect."
            )
        }

        SettingsSection("Sounds & vibration") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.VolumeUp,
                    title = "Phone ringtone",
                    subtitle = "Pick the default ringtone (system picker)"
                ) {
                    val picker = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Phone ringtone")
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                        RingtoneManager.getActualDefaultRingtoneUri(
                            context, RingtoneManager.TYPE_RINGTONE
                        )?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, it) }
                    }
                    runCatching { ringtoneLauncher.launch(picker) }
                        .onFailure { viewModel.showMessage("No ringtone picker on this device.") }
                }
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Default.Vibration,
                    title = "Vibrate on incoming calls",
                    subtitle = if (preferences.vibrateOnCall) "On" else "Off",
                    checked = preferences.vibrateOnCall,
                    onCheckedChange = viewModel::setVibrateOnCall,
                    explanation = "Cairn vibrates while a call rings, on top of your " +
                        "system sound mode. Silent mode still wins."
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.VolumeUp,
                    title = "System sounds & vibration",
                    subtitle = "Volumes, Do Not Disturb and haptics (system)"
                ) { openSystem(Intent(Settings.ACTION_SOUND_SETTINGS)) }
            }
        }

        SettingsSection("Call screen") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.Badge,
                    title = "Caller ID Display",
                    subtitle = "What the call screen shows for known callers",
                    value = if (preferences.callerIdDisplay == "number_only") "Number" else "Name + no."
                ) { callerIdPickerOpen = true }
                SettingsDivider()
                CallWallpaperRow(
                    path = preferences.callWallpaperPath,
                    isVideo = preferences.callWallpaperIsVideo,
                    onPick = {
                        runCatching {
                            wallpaperLauncher.launch(arrayOf("image/*", "video/*"))
                        }.onFailure { viewModel.showMessage("No file picker on this device.") }
                    },
                    onClear = { viewModel.clearWallpaper(context) }
                )
            }
            SettingsNote(
                "A contact's own photo always wins. The wallpaper shows behind " +
                    "calls from people without a photo; video loops muted."
            )
        }

        SettingsSection("Advanced") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.PhoneAndroid,
                    title = "Default phone app",
                    subtitle = if (isDefaultDialer) {
                        "Cairn handles your calls"
                    } else {
                        "Calls still open in your old phone app"
                    },
                    value = if (isDefaultDialer) "Default" else "Not default"
                ) {
                    val intent = CallActions.requestDefaultDialerIntent(context)
                    if (intent == null) {
                        viewModel.showMessage("Cairn is already your default phone app.")
                    } else {
                        runCatching { roleLauncher.launch(intent) }
                            .onFailure { openSystem(intent) }
                    }
                }
                if (Build.VERSION.SDK_INT >= 34) {
                    SettingsDivider()
                    SettingsNavRow(
                        icon = Icons.Default.PhoneAndroid,
                        title = "Full-screen incoming calls",
                        subtitle = if (canUseFullScreenIntent) {
                            "Incoming calls can take over the screen"
                        } else {
                            "Android is blocking the full-screen call screen — tap to allow it"
                        },
                        value = if (canUseFullScreenIntent) "Allowed" else "Blocked"
                    ) {
                        if (!canUseFullScreenIntent) {
                            openSystem(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        } else {
                            viewModel.showMessage(
                                "Full-screen incoming calls are allowed."
                            )
                        }
                    }
                }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.PhoneAndroid,
                    title = "Incoming call alerts",
                    subtitle = if (incomingAlertsOk) {
                        "Banner and notification shade entry are on"
                    } else {
                        "Notifications are off or blocked — incoming " +
                            "calls may not show. Tap to fix"
                    },
                    value = if (incomingAlertsOk) "On" else "Off"
                ) {
                    when {
                        incomingAlertsOk -> viewModel.showMessage(
                            "Incoming call alerts are on."
                        )
                        Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(
                                context, Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED ->
                            notificationPermissionLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                            )
                        else -> openSystem(
                            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .putExtra(
                                    Settings.EXTRA_CHANNEL_ID,
                                    com.cairn.app.telephony.CairnInCallService
                                        .CHANNEL_INCOMING
                                )
                        )
                    }
                }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Tune,
                    title = "App permissions",
                    subtitle = "Contacts, call log, calls and notifications (system)"
                ) {
                    openSystem(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Palette,
                    title = "Appearance",
                    subtitle = "Theme and accent colour"
                ) { onOpenAppearance() }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Lock,
                    title = "Security",
                    subtitle = "App lock and screenshot protection"
                ) { onOpenSecurity() }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Backup,
                    title = "Backup",
                    subtitle = "Encrypted backup and restore"
                ) { onOpenBackup() }
            }
        }

        SettingsSection("Carrier features") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.CellTower,
                    title = "Call forwarding — always",
                    subtitle = "Forward every call to another number"
                ) { forwardingCode = "*21*" to "Forward all calls" }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.CellTower,
                    title = "Call forwarding — when busy",
                    subtitle = "Forward only while you're on a call"
                ) { forwardingCode = "*67*" to "Forward when busy" }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.CellTower,
                    title = "Call forwarding — no answer",
                    subtitle = "Forward when you don't pick up"
                ) { forwardingCode = "*61*" to "Forward on no answer" }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.CellTower,
                    title = "Turn off all forwarding",
                    subtitle = "Sends ##21# to your carrier"
                ) { dialCarrierCode(context, "##21#") { viewModel.showMessage(it) } }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.CellTower,
                    title = "Call waiting — turn on",
                    subtitle = "Sends *43# to your carrier"
                ) { dialCarrierCode(context, "*43#") { viewModel.showMessage(it) } }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.CellTower,
                    title = "Call waiting — turn off",
                    subtitle = "Sends #43# to your carrier"
                ) { dialCarrierCode(context, "#43#") { viewModel.showMessage(it) } }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.CellTower,
                    title = "Check call waiting status",
                    subtitle = "Sends *#43# to your carrier"
                ) { dialCarrierCode(context, "*#43#") { viewModel.showMessage(it) } }
            }
            SettingsNote(
                "These are standard GSM carrier codes. Cairn opens your dialer " +
                    "with the code filled in — you press call to send it. Whether " +
                    "they work (and what they cost) depends on your carrier and " +
                    "plan; on dual-SIM phones the code applies to the SIM you call from."
            )
        }

        SettingsSection("About") {
            CairnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(54.dp)) {
                        CairnMark(width = 50.dp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Cairn",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Local-first contacts & call-history archive",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape) {
                        Text(
                            "v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (startRoutePickerOpen) {
        SettingsChoiceDialog(
            title = "Open Cairn to",
            options = listOf(
                "recents" to "Recents",
                "contacts" to "Contacts",
                "home" to "Home",
                "dialpad" to "Dialpad"
            ),
            selected = preferences.startRoute,
            onSelect = viewModel::setStartRoute,
            onDismiss = { startRoutePickerOpen = false }
        )
    }
    if (simPickerOpen) {
        SettingsChoiceDialog(
            title = "SIM selection",
            options = listOf(
                "ask" to "Ask every time",
                "sim1" to "Always SIM 1",
                "sim2" to "Always SIM 2"
            ),
            selected = preferences.simSelectionMode,
            onSelect = viewModel::setSimSelectionMode,
            onDismiss = { simPickerOpen = false }
        )
    }
    if (callerIdPickerOpen) {
        SettingsChoiceDialog(
            title = "Caller ID Display",
            options = listOf(
                "name_number" to "Name + number",
                "number_only" to "Number only"
            ),
            selected = preferences.callerIdDisplay,
            onSelect = viewModel::setCallerIdDisplay,
            onDismiss = { callerIdPickerOpen = false }
        )
    }
    forwardingCode?.let { (prefix, label) ->
        ForwardingDialog(
            label = label,
            onDismiss = { forwardingCode = null },
            onConfirm = { number ->
                forwardingCode = null
                dialCarrierCode(context, "$prefix$number#") { viewModel.showMessage(it) }
            }
        )
    }
}

@Composable
private fun CallWallpaperRow(
    path: String?,
    isVideo: Boolean,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Preview thumbnail (image) or a video tile.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 50.dp, height = 72.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                val bitmap by produceState<ImageBitmap?>(initialValue = null, path, isVideo) {
                    value = if (path != null && !isVideo) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val file = File(path)
                                if (file.exists()) {
                                    BitmapFactory.decodeFile(path)?.asImageBitmap()
                                } else {
                                    null
                                }
                            }.getOrNull()
                        }
                    } else {
                        null
                    }
                }
                when {
                    bitmap != null -> Image(
                        bitmap = bitmap!!,
                        contentDescription = "Call wallpaper preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    isVideo && path != null -> Icon(
                        Icons.Default.Movie,
                        contentDescription = "Video call wallpaper",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    else -> Icon(
                        Icons.Default.Wallpaper,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Call wallpaper",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    when {
                        path == null -> "No wallpaper — accent gradient is used"
                        isVideo -> "Video wallpaper set"
                        else -> "Picture wallpaper set"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row {
            PillButton(
                text = if (path == null) "Pick image or video" else "Change wallpaper",
                icon = Icons.Default.Wallpaper,
                onClick = onPick
            )
            if (path != null) {
                Spacer(Modifier.width(10.dp))
                TextButton(onClick = onClear) { Text("Clear") }
            }
        }
    }
}

@Composable
private fun ForwardingDialog(
    label: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var number by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text(
                    "Enter the number calls should forward to. Cairn opens the " +
                        "dialer with the carrier code filled in — press call to send it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text("Forward to") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = number.trim().length >= 3,
                onClick = { onConfirm(number.trim()) }
            ) { Text("Open dialer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun openIntent(context: Context, intent: Intent, onError: (String) -> Unit) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { onError("That system screen isn't available on this device.") }
}

/** Open the dialer pre-filled with a carrier code; the user presses call. */
private fun dialCarrierCode(context: Context, code: String, onError: (String) -> Unit) {
    val uri = Uri.parse("tel:${Uri.encode(code)}")
    openIntent(context, Intent(Intent.ACTION_DIAL, uri), onError)
}
