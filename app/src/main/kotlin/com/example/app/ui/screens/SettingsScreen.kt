package com.example.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.app.BuildConfig
import com.example.app.data.local.AppLockStore
import com.example.app.data.local.AppThemeMode
import com.example.app.data.local.ThemeStore
import com.example.app.data.model.RecoveryStatus
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.AuthRepository
import com.example.app.ui.components.BuiltInAvatar
import com.example.app.ui.components.GithubIcon
import com.example.app.ui.components.ProfilePhotoViewer
import com.example.app.ui.components.clickableScale
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.QrCodes
import com.example.app.ui.components.SectionLabelCaps
import com.example.app.ui.components.SettingRowCard
import com.example.app.ui.components.SheetTitle
import com.example.app.ui.components.TabutBottomSheet
import com.example.app.ui.components.TabutLogo
import com.example.app.ui.components.TabutSwitch
import com.example.app.ui.components.TabutToast
import com.example.app.ui.components.AboutUpdateCard
import com.example.app.ui.components.builtInAvatarAsset
import com.example.app.ui.components.builtInAvatarIndex
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.destructiveRed
import com.example.app.update.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import com.example.app.ui.components.tabutInputColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    session: Session,
    themeStore: ThemeStore,
    callPrefsStore: com.example.app.data.local.CallPrefsStore,
    api: ApiClient,
    repository: com.example.app.data.repository.ChatRepository,
    appLockStore: AppLockStore,
    authRepository: AuthRepository,
    updateManager: UpdateManager,
    onLogout: () -> Unit,
    onScanDeviceCode: () -> Unit,
    onAccountDeleted: () -> Unit,
    listState: LazyListState,
    scrollToTopSignal: Int,
    modifier: Modifier = Modifier,
) {
    val mode by themeStore.mode.collectAsState(initial = AppThemeMode.LIGHT)
    val showCallTimer by callPrefsStore.showCallTimer.collectAsState(initial = true)
    val lockState by appLockStore.state.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    // The Settings tab was tapped: smoothly scroll back to
    // the very top of the list. Already at the top does nothing.
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0 &&
            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
        ) {
            listState.animateScrollToItem(0)
        }
    }
    val prefs = remember(session.username) { context.getSharedPreferences("tabut_profiles", android.content.Context.MODE_PRIVATE) }
    var displayName by rememberSaveable(session.username) { mutableStateOf(session.username) }
    var editName by remember { mutableStateOf(false) }

    var logoutDialog by remember { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var recoveryOpen by remember { mutableStateOf(false) }
    var devicesOpen by remember { mutableStateOf(false) }
    var appIconOpen by remember { mutableStateOf(false) }
    var showMyQr by remember { mutableStateOf(false) }
    var showLockSetup by remember { mutableStateOf(false) }
    var showLockVerify by remember { mutableStateOf(false) }
    var showLockDelay by remember { mutableStateOf(false) }
    var changeLock by remember { mutableStateOf(false) }
    var photoSheetOpen by remember { mutableStateOf(false) }
    var photoOpen by remember { mutableStateOf(false) }
    var photoManagerOpen by remember { mutableStateOf(false) }
    var editorUri by remember { mutableStateOf<Uri?>(null) }
    var capturedFile by remember { mutableStateOf<File?>(null) }
    var avatarPickerOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var wordsSet by remember { mutableStateOf<Boolean?>(null) }
    // Background connection: Android's battery optimizer can
    // kill Tabut in the background so nothing arrives. The row
    // below opens the system exemption dialog; refresh its
    // state whenever Settings comes back to the front.
    var batteryOk by remember {
        mutableStateOf(
            runCatching {
                (context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager)
                    .isIgnoringBatteryOptimizations(context.packageName)
            }.getOrDefault(false),
        )
    }
    val settingsLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(settingsLifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                batteryOk = runCatching {
                    (context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager)
                        .isIgnoringBatteryOptimizations(context.packageName)
                }.getOrDefault(false)
            }
        }
        settingsLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { settingsLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var recoveryStatus by remember { mutableStateOf<RecoveryStatus?>(null) }
    var cancelRecoveryOpen by remember { mutableStateOf(false) }
    // Saved photo from the first frame: no built-in avatar
    // flash while a refresh runs behind it (v3.16.5). The
    // circle draws the decoded bitmap itself — the same
    // copy the full-screen viewer shows — instead of
    // handing Coil a WebP file named .jpg, which could
    // error out to the built-in house while the DP was
    // right there inside (v4.2.2).
    var avatarBitmap by remember {
        mutableStateOf(
            repository.peekAvatarBitmap(session.username, null)
                ?: File(context.filesDir, "avatar_${session.username.lowercase()}.jpg")
                    .takeIf { it.exists() && it.length() > 0 }
                    ?.let { BitmapFactory.decodeFile(it.absolutePath) },
        )
    }
    val hasAvatar = avatarBitmap != null
    val darkOn = mode == AppThemeMode.DARK || mode == AppThemeMode.AMOLED

    fun avatarFile() = File(context.filesDir, "avatar_${session.username.lowercase()}.jpg")

    suspend fun refreshAvatar() {
        val file = avatarFile()
        if (file.exists() && BitmapFactory.decodeFile(file.absolutePath) == null) file.delete()
        // My photo is stored encrypted on the server; fetch and
        // decrypt it through the repository.
        runCatching {
            val bitmap = repository.loadAvatarBitmap(session.username, 512)
            if (bitmap != null) {
                avatarBitmap = bitmap
                if (!file.exists()) {
                    file.writeBytes(com.example.app.data.media.MediaConverter.bitmapToWebP(bitmap, quality = 85))
                }
            }
        }
    }

    fun uploadPhoto(bitmap: Bitmap) {
        scope.launch {
            busy = true
            runCatching {
                val scale = minOf(1f, 512f / maxOf(bitmap.width, bitmap.height))
                val bmp = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
                // Converted to WebP and uploaded encrypted; the
                // key is shared with buddies over E2EE.
                val bytes = repository.uploadMyAvatar(bmp)
                avatarFile().writeBytes(bytes)
                avatarBitmap = bmp
            }.onSuccess {
                TabutToast.show("Profile photo updated")
            }.onFailure { message = it.message }
            busy = false
        }
    }

    LaunchedEffect(session.username) {
        prefs.getString("display_name_${session.username.lowercase()}", null)?.takeIf { it.isNotBlank() }?.let { displayName = it }
        val profile = runCatching { api.profile(session.token, session.username) }.getOrNull()
        profile?.displayName?.takeIf { it.isNotBlank() }?.let {
            displayName = it
            prefs.edit().putString("display_name_${session.username.lowercase()}", it).apply()
        }
        if (profile != null && !profile.hasAvatar) {
            // The server has no DP for me (fresh account on
            // the new server) but this phone still holds the
            // photo the viewer shows: put it back up
            // encrypted instead of deleting the only copy,
            // so the circle here and everyone else's list
            // show it again (v4.2.2).
            val local = avatarBitmap
                ?: avatarFile().takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) }
            if (local != null) {
                avatarBitmap = local
                runCatching { repository.uploadMyAvatar(local) }
                    .onSuccess { avatarFile().writeBytes(it) }
            } else {
                avatarFile().delete()
                avatarBitmap = null
            }
        } else refreshAvatar()
        runCatching { api.recoveryWordsStatus(session.token) }.onSuccess { wordsSet = it }
        runCatching { api.recoveryStatus(session.token) }.onSuccess { recoveryStatus = it }
    }

    // Profile photos go through Tabut's own Photo manager
    // and editor (crop / rotate / markup), exactly like chat,
    // group and story photos — never the system picker.
    fun uploadEditedPhoto(jpeg: ByteArray) {
        val bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        if (bmp != null) uploadPhoto(bmp) else message = "Could not read photo"
    }
    // Tabut's own camera for the profile photo too — never the
    // phone's default camera app.
    var cameraOpen by remember { mutableStateOf(false) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) cameraOpen = true else message = "Camera permission is required."
    }
    fun launchCamera() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            cameraOpen = true
        } else {
            cameraPermission.launch(android.Manifest.permission.CAMERA)
        }
    }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.W800, modifier = Modifier.weight(1f))
                IconButton({ showMyQr = true }) { Icon(Icons.Outlined.QrCode, "My QR code", Modifier.size(25.dp)) }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    when {
                        busy -> Box(Modifier.size(com.example.app.ui.theme.AppDimens.AvatarProfile), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(40.dp), strokeWidth = 3.dp) }
                        avatarBitmap != null -> Image(
                            bitmap = avatarBitmap!!.asImageBitmap(),
                            contentDescription = "Profile photo",
                            modifier = Modifier.size(com.example.app.ui.theme.AppDimens.AvatarProfile).clip(CircleShape).clickableScale(0.97f) { photoOpen = true },
                            contentScale = ContentScale.Crop,
                        )
                        else -> BuiltInAvatar(builtInAvatarIndex(session.username), modifier = Modifier.clickableScale(0.97f) { photoOpen = true }, size = com.example.app.ui.theme.AppDimens.AvatarProfile)
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(TabutColors.Blue)
                            .clickable { photoSheetOpen = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.PhotoCamera, "Change photo", Modifier.size(21.dp), tint = Color.White) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp).clickableScale(0.98f) { editName = true }) {
                    Text(displayName.ifBlank { session.username }, fontSize = 22.sp, fontWeight = FontWeight.W800)
                    IconButton({ editName = true }, Modifier.size(30.dp)) { Icon(Icons.Outlined.Edit, "Change display name", Modifier.size(17.dp)) }
                }
                // The username is not shown on the profile — it is
                // already inside the QR code and invite link.
                // Removing the photo lives in the camera-icon
                // sheet (v3.14.9), not as a button under the name.
            }
        }
        item { SectionLabelCaps("Appearance") }
        item {
            SettingRowCard(
                Icons.Outlined.DarkMode, "Dark mode", "Light or dark theme",
                trailing = {
                    TabutSwitch(darkOn) { scope.launch { themeStore.setMode(if (it) AppThemeMode.DARK else AppThemeMode.LIGHT) } }
                },
            ) { scope.launch { themeStore.setMode(if (darkOn) AppThemeMode.LIGHT else AppThemeMode.DARK) } }
        }
        item {
            SettingRowCard(
                Icons.Outlined.Apps, "App icon",
                "Change the icon and name on your home screen",
            ) { appIconOpen = true }
        }
        item { SectionLabelCaps("Chat") }
        item {
            SettingRowCard(
                Icons.Outlined.Lock, "App lock", "Lock Tabut with a password",
                trailing = {
                    TabutSwitch(lockState.enabled) { if (it) showLockSetup = true else showLockVerify = true }
                },
            ) { if (lockState.enabled) showLockVerify = true else showLockSetup = true }
        }
        if (lockState.enabled) {
            item {
                SettingRowCard(
                    Icons.Outlined.Timer, "Lock after",
                    trailing = { Text(AppLockStore.delayLabel(lockState.delaySeconds), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                ) { showLockDelay = true }
            }
            item {
                SettingRowCard(Icons.Outlined.Password, "Change app-lock password") { changeLock = true }
            }
        }
        item { SectionLabelCaps("Calls") }
        item {
            SettingRowCard(
                Icons.Outlined.Timer, "Call timer", "Show call time at the top during a call",
                trailing = {
                    TabutSwitch(showCallTimer) { scope.launch { callPrefsStore.setShowCallTimer(it) } }
                },
            ) { scope.launch { callPrefsStore.setShowCallTimer(!showCallTimer) } }
        }
        item {
            SettingRowCard(
                Icons.Outlined.NotificationsActive, "Instant delivery",
                if (batteryOk) "On — messages and calls arrive instantly, no notification shown"
                else "Tap to allow — lets Tabut wake instantly for messages and calls",
                trailing = {
                    Text(
                        if (batteryOk) "On" else "Off",
                        color = if (batteryOk) com.example.app.ui.theme.AppColors.Success else MaterialTheme.colorScheme.error,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.W700,
                    )
                },
            ) {
                if (!batteryOk) {
                    val request = Intent(
                        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}"),
                    )
                    val opened = runCatching { context.startActivity(request) }.isSuccess
                    if (!opened) {
                        runCatching {
                            context.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                }
            }
        }
        item { SectionLabelCaps("Devices") }
        item {
            SettingRowCard(Icons.Outlined.Devices, "Link a device", "See where you're logged in") { devicesOpen = true }
        }
        item { SectionLabelCaps("About") }
        item { AboutUpdateCard(updateManager) }
        item {
            SettingRowCard(GithubIcon, "Open source", "github.com/${BuildConfig.GITHUB_UPDATE_REPO}", external = true) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${BuildConfig.GITHUB_UPDATE_REPO}"))) }
            }
        }
        item {
            SettingRowCard(Icons.Outlined.Code, "Developer Contact", "masudibnbelat.vercel.app", external = true) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://masudibnbelat.vercel.app"))) }
            }
        }
        item { SectionLabelCaps("Account") }
        if (recoveryStatus?.pending == true) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Password recovery pending", fontWeight = FontWeight.W700, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                        val effectiveAt = recoveryStatus?.effectiveAt ?: 0L
                        Text(
                            if (effectiveAt > 0L) {
                                val whenText = java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.getDefault())
                                    .format(java.util.Date(effectiveAt * 1000))
                                "A new password takes effect on $whenText. If that was not you, cancel it now."
                            } else {
                                "A password recovery was requested for this account. If that was not you, cancel it now."
                            },
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = destructiveRed(),
                            shape = RoundedCornerShape(AppDimens.RadiusPill),
                            modifier = Modifier.fillMaxWidth().clickableScale(0.97f) { cancelRecoveryOpen = true },
                        ) {
                            Text("Cancel recovery", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 13.dp), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        item {
            SettingRowCard(Icons.Outlined.Key, "Recovery words", when (wordsSet) { true -> "Set"; false -> "Not set"; null -> "1-3 words to reset your password" }) { recoveryOpen = true }
        }
        item {
            SettingRowCard(Icons.Outlined.ExitToApp, "Log out", "Sign out of Tabut on this phone", destructive = true, showChevron = false) { logoutDialog = true }
        }
        item {
            SettingRowCard(Icons.Outlined.DeleteForever, "Delete account", "Permanently delete your account", destructive = true, showChevron = false) { deleteConfirm = true }
        }
    }

    if (photoSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { photoSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            scrimColor = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) },
        ) {
            Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).navigationBarsPadding().padding(bottom = 24.dp)) {
                Text("Change photo", fontSize = 20.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(horizontal = 20.dp))
                Text("Pick a new profile photo.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                Spacer(Modifier.height(8.dp))
                SettingRowCard(Icons.Outlined.Image, "Choose from gallery", "Pick from your photos") {
                    photoSheetOpen = false
                    photoManagerOpen = true
                }
                SettingRowCard(Icons.Outlined.CameraAlt, "Take a photo", "Use the camera") {
                    photoSheetOpen = false
                    launchCamera()
                }
                SettingRowCard(Icons.Outlined.Face, "Choose an avatar", "Built-in illustrations") {
                    photoSheetOpen = false
                    avatarPickerOpen = true
                }
                if (hasAvatar) {
                    SettingRowCard(Icons.Outlined.DeleteForever, "Remove photo", "Go back to the built-in avatar", destructive = true, showChevron = false) {
                        photoSheetOpen = false
                        scope.launch {
                            runCatching { repository.deleteMyAvatar() }.onSuccess {
                                avatarBitmap = null
                                avatarFile().delete()
                                TabutToast.show("Profile photo removed")
                            }.onFailure { message = it.message }
                        }
                    }
                }
            }
        }
    }

    // The camera, photo manager and editor sit inside the
    // same padded area as the settings list: without this
    // box they fill the whole screen and their bottom
    // buttons hide behind the bottom navigation bar.
    Box(modifier.fillMaxSize()) {
        if (cameraOpen) {
            CameraScreen(
                onBack = { cameraOpen = false },
                onCaptured = { file ->
                    cameraOpen = false
                    capturedFile = file
                    editorUri = Uri.fromFile(file)
                },
                onOpenGallery = { cameraOpen = false; photoManagerOpen = true },
            )
        }

        if (photoManagerOpen) {
            PhotoManagerScreen(
                onBack = { photoManagerOpen = false },
                onPick = { uri -> photoManagerOpen = false; editorUri = uri },
            )
        }
        editorUri?.let { uri ->
            PhotoEditorScreen(
                uri = uri,
                onBack = {
                    editorUri = null
                    capturedFile?.delete()
                    capturedFile = null
                },
                onSend = { bytes, _ ->
                    editorUri = null
                    capturedFile?.delete()
                    capturedFile = null
                    uploadEditedPhoto(bytes)
                },
                confirmLabel = "Set profile photo",
                squareCrop = true,
            )
        }
    }
    androidx.activity.compose.BackHandler(enabled = photoManagerOpen || editorUri != null || cameraOpen) {
        photoManagerOpen = false
        if (editorUri != null) {
            editorUri = null
            capturedFile?.delete()
            capturedFile = null
        }
        cameraOpen = false
    }

    if (avatarPickerOpen) {
        var selected by remember { mutableIntStateOf(builtInAvatarIndex(session.username)) }
        ModalBottomSheet(
            onDismissRequest = { avatarPickerOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            scrimColor = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) },
        ) {
            Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).navigationBarsPadding().padding(bottom = 24.dp)) {
                Text("Choose an avatar", fontSize = 20.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(horizontal = 20.dp))
                Text("Built-in illustrations — pick one, no photo needed.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                LazyVerticalGrid(
                    GridCells.Fixed(3),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.height(340.dp),
                ) {
                    items((1..12).toList()) { index ->
                        Box(
                            Modifier
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .then(if (selected == index) Modifier.border(1.5.dp, TabutColors.Blue, CircleShape) else Modifier)
                                .clickable { selected = index },
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(builtInAvatarAsset(index), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
                PillButton(
                    "Save",
                    onClick = {
                        avatarPickerOpen = false
                        scope.launch {
                            val bmp = withContext(Dispatchers.IO) {
                                runCatching {
                                    context.assets.open("avatars_webp/avatar_${selected.toString().padStart(2, '0')}.webp").use { BitmapFactory.decodeStream(it) }
                                }.getOrNull()
                            }
                            if (bmp != null) uploadPhoto(bmp) else message = "Could not load avatar"
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                )
            }
        }
    }

    if (editName) EditProfileDialog(
        initialName = displayName,
        initialUsername = session.username,
        onDismiss = { editName = false },
        onSave = { name, username ->
            scope.launch {
                busy = true
                var failed: String? = null
                if (name != displayName) {
                    runCatching { api.setDisplayName(session.token, name) }.onSuccess {
                        displayName = name
                        prefs.edit().putString("display_name_${session.username.lowercase()}", name).apply()
                    }.onFailure { failed = it.message }
                }
                if (failed == null && username != session.username) {
                    runCatching { authRepository.changeUsername(username) }
                        .onFailure { failed = it.message }
                }
                busy = false
                if (failed == null) editName = false else message = failed
            }
        },
    )
    if (photoOpen) {
        ProfilePhotoViewer(session.username, displayName.ifBlank { session.username }) { photoOpen = false }
    }
    if (showMyQr) {
        com.example.app.ui.components.QrModal(
            title = "My QR code",
            qrContent = QrCodes.inviteLink(session.username),
            label = "@${session.username}",
            copyText = QrCodes.inviteLink(session.username),
            onDismiss = { showMyQr = false },
        )
    }

    if (appIconOpen) AppIconSheet(onDismiss = { appIconOpen = false })
    if (devicesOpen) LinkedDevicesSheet(
        api = api,
        token = session.token,
        ownDeviceId = repository.ownDeviceId(),
        onDismiss = { devicesOpen = false; scope.launch { repository.refreshDevices() } },
        onAdd = { devicesOpen = false; onScanDeviceCode() },
    )
    if (recoveryOpen) RecoveryWordsSheet(wordsSet == true, api, session.token, onDismiss = { recoveryOpen = false }, onSaved = {
        recoveryOpen = false; wordsSet = true; message = "Recovery words saved."
    })
    if (deleteConfirm) TabutBottomSheet(onDismiss = { deleteConfirm = false }) {
        SheetTitle("Delete account?")
        Text("This is permanent and cannot be undone. Your account, stories and group memberships will be deleted from the server, and this phone's chats and local data will be wiped.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        Surface(
            color = destructiveRed(),
            shape = RoundedCornerShape(AppDimens.RadiusPill),
            modifier = Modifier.fillMaxWidth().clickableScale(0.97f) { deleteConfirm = false; deleteDialog = true },
        ) {
            Text("Delete account", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
        }
        TextButton({ deleteConfirm = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
    }
    if (deleteDialog) DeleteAccountSheet(wordsSet, session.username, api, onSetWords = { deleteDialog = false; recoveryOpen = true }, onDismiss = { deleteDialog = false }, onDeleted = onAccountDeleted)
    if (cancelRecoveryOpen) TabutBottomSheet(onDismiss = { cancelRecoveryOpen = false }) {
        SheetTitle("Cancel password recovery?")
        Text("The pending recovery will be stopped and your current password stays active.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        Surface(
            color = destructiveRed(),
            shape = RoundedCornerShape(AppDimens.RadiusPill),
            modifier = Modifier.fillMaxWidth().clickableScale(0.97f) {
                cancelRecoveryOpen = false
                scope.launch {
                    runCatching { api.cancelRecovery(session.token) }
                        .onSuccess {
                            recoveryStatus = RecoveryStatus(pending = false, status = "cancelled")
                            message = "Recovery cancelled. Your current password stays active."
                        }
                        .onFailure { message = it.message ?: "Could not cancel the recovery. Try again." }
                }
            },
        ) {
            Text("Cancel recovery", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
        }
        TextButton({ cancelRecoveryOpen = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Keep recovery") }
    }
    if (showLockSetup) AppLockSetupDialog(onDismiss = { showLockSetup = false }, onSetPin = { appLockStore.setPin(it) })
    if (showLockVerify) AppLockVerifyDialog(appLockStore, onDismiss = { showLockVerify = false }, onVerified = { appLockStore.disable(); showLockVerify = false })
    if (changeLock) AppLockSetupDialog(onDismiss = { changeLock = false }, onSetPin = { appLockStore.setPin(it) })
    if (showLockDelay) TabutBottomSheet(onDismiss = { showLockDelay = false }) {
        SheetTitle("Lock Tabut after leaving")
        AppLockStore.DELAYS.forEach { seconds ->
            TextButton({ appLockStore.setDelay(seconds); showLockDelay = false }, modifier = Modifier.fillMaxWidth()) {
                Text(AppLockStore.delayLabel(seconds), modifier = Modifier.fillMaxWidth())
            }
        }
        TextButton({ showLockDelay = false }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
    }
    if (logoutDialog) TabutBottomSheet(onDismiss = { logoutDialog = false }) {
        SheetTitle("Log out?")
        Text("Your chats stay on this phone. You can log back in anytime.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        Surface(
            color = destructiveRed(),
            shape = RoundedCornerShape(AppDimens.RadiusPill),
            modifier = Modifier.fillMaxWidth().clickableScale(0.97f) { logoutDialog = false; onLogout() },
        ) {
            Text("Log out", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
        }
        TextButton({ logoutDialog = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
    }
    message?.let { text ->
        TabutBottomSheet(onDismiss = { message = null }) {
            SheetTitle("Tabut")
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            PillButton("OK", { message = null }, Modifier.fillMaxWidth())
        }
    }
}

/** One edit sheet for the profile: name and username together. */
@Composable fun EditProfileDialog(
    initialName: String,
    initialUsername: String,
    onDismiss: () -> Unit,
    onSave: (name: String, username: String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var username by remember { mutableStateOf(initialUsername) }
    var error by remember { mutableStateOf<String?>(null) }
    TabutBottomSheet(onDismiss = onDismiss) {
        SheetTitle("Edit profile")
        OutlinedTextField(
            name, { name = it },
            singleLine = true,
            label = { Text("Name") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = tabutInputColors(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            username, { username = it },
            singleLine = true,
            label = { Text("Username") },
            prefix = { Text("@") },
            supportingText = error?.let { { Text(it) } }
                ?: { Text("4-32 lowercase letters, digits, dots or underscores.") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = tabutInputColors(),
        )
        Spacer(Modifier.height(16.dp))
        PillButton("Save", {
            val cleanName = name.trim()
            val cleanUsername = username.trim().removePrefix("@").lowercase()
            when {
                cleanName.isEmpty() -> error = "Enter a name."
                cleanName.length > 32 -> error = "Name can be at most 32 characters."
                !Regex("[a-z][a-z0-9._]{3,31}").matches(cleanUsername) ->
                    error = "Username: 4-32 lowercase letters, digits, dots or underscores, starting with a letter."
                else -> onSave(cleanName, cleanUsername)
            }
        }, Modifier.fillMaxWidth())
        TextButton(onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
    }
}

@Composable fun EditTextDialog(title: String, label: String, initial: String, max: Int = 32, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    TabutBottomSheet(onDismiss = onDismiss) {
        SheetTitle(title)
        OutlinedTextField(
            text, { text = it },
            singleLine = true,
            label = { Text(label) },
            supportingText = error?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        colors = tabutInputColors(),
)
        if (title == "Change username") {
            Text("4-32 lowercase letters, digits, dots or underscores.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        PillButton("Save", {
            val clean = text.trim()
            when {
                clean.isEmpty() -> error = "Enter a name."
                title == "Change username" && !Regex("[a-z][a-z0-9._]{3,31}").matches(clean) -> error = "Use 4-32 lowercase letters, digits, dots or underscores, starting with a letter."
                else -> onSave(clean)
            }
        }, Modifier.fillMaxWidth())
        TextButton(onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
    }
}
