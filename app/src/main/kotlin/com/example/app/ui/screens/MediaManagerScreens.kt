package com.example.app.ui.screens

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.VideoView
import com.example.app.data.local.GalleryPhoto
import com.example.app.data.local.GalleryVideo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.app.ui.components.EmptyIllustration
import com.example.app.ui.components.ListRowCard
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.TabutToast
import com.example.app.ui.components.clickableScale
import com.example.app.ui.components.pressScale
import com.example.app.ui.theme.AppColors
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.scaled
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Shared permission helper
// ---------------------------------------------------------------------------

private fun mediaPermission(video: Boolean): String = when {
    Build.VERSION.SDK_INT >= 33 && video -> Manifest.permission.READ_MEDIA_VIDEO
    Build.VERSION.SDK_INT >= 33 -> Manifest.permission.READ_MEDIA_IMAGES
    else -> Manifest.permission.READ_EXTERNAL_STORAGE
}

@Composable
private fun rememberMediaPermission(video: Boolean): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    val permission = mediaPermission(video)
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    return granted to { launcher.launch(permission) }
}

@Composable
private fun ManagerHeader(title: String, onBack: () -> Unit, topInset: Boolean = false) {
    // topInset: the inbox/group flows draw this manager as a
    // full-screen overlay with no scaffold above it, so the
    // header must clear the status bar itself — without it
    // "Photos" slides up under the clock. Story/Settings
    // already sit inside the home scaffold's top padding,
    // so they pass false and no blank strip comes back.
    Row(
        (if (topInset) Modifier.statusBarsPadding() else Modifier)
            .fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(40.dp).pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.9f),
        ) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", Modifier.size(AppDimens.IconLg.scaled()))
        }
        Text(title, fontSize = AppDimens.TextTitle.scaled(), fontWeight = FontWeight.W700)
    }
}

@Composable
private fun PermissionGate(video: Boolean, onAllow: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(horizontal = 36.dp),
        ) {
            EmptyIllustration(
                icon = if (video) Icons.Outlined.Videocam else Icons.Outlined.Image,
                title = if (video) "Allow video access" else "Allow photo access",
                subtitle = if (video) "Tabut needs access to your videos to show them here." else "Tabut needs access to your photos to show them here.",
            )
            PillButton("Allow access", { onAllow() }, Modifier.fillMaxWidth(0.7f))
        }
    }
}

// ---------------------------------------------------------------------------
// Photo manager: gallery grid -> editor
// ---------------------------------------------------------------------------


/**
 * Recent | Folders switch for the media managers: Recent
 * is the gallery grid (newest first), Folders is the
 * phone's folder list.
 */
@Composable
private fun ManagerTabs(tab: Int, onTab: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("Recent", "Folders").forEachIndexed { index, label ->
            val selected = tab == index
            Surface(
                color = if (selected) AppColors.Primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                modifier = Modifier.weight(1f).clickableScale(0.96f) { onTab(index) },
            ) {
                Text(
                    label,
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.W700,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
        }
    }
}

/** One phone folder (MediaStore bucket) with its cover item. */
private data class MediaFolder(val name: String, val count: Int, val coverUri: Uri)

/** Folder row in the manager's folder list: cover, name, count. */
@Composable
private fun MediaFolderRow(name: String, count: Int, countLabel: String, cover: @Composable () -> Unit, onClick: () -> Unit) {
    ListRowCard(
        title = name,
        subtitle = "$count $countLabel",
        onClick = onClick,
        leading = {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(AppDimens.RadiusMd.scaled()))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) { cover() }
        },
        trailing = {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                "Open folder",
                Modifier.size(AppDimens.IconMd.scaled()),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

@Composable
fun PhotoManagerScreen(
    onBack: () -> Unit,
    onPick: (Uri) -> Unit,
    // Chat send flow (v3.14.6): when set, tapping a photo
    // SELECTS it instead of jumping straight to the editor,
    // and a Preview | Send bar appears — several photos can
    // be selected and sent together. Preview opens the
    // editor for the one selected photo. Other flows
    // (story/profile/group photo) keep tap = preview.
    onSendSelected: ((List<Uri>) -> Unit)? = null,
    topInset: Boolean = false,
) {
    val context = LocalContext.current
    val (granted, request) = rememberMediaPermission(video = false)
    // Pre-scanned cache: photos appear instantly on entry; a
    // quiet background refresh keeps the list current.
    val photos by com.example.app.data.local.DeviceMediaCache.photos.collectAsState()
    val scanning by com.example.app.data.local.DeviceMediaCache.scanningPhotos.collectAsState()
    val loading = scanning && photos.isEmpty()
    // The manager opens on Recent: every photo, newest
    // first, gallery-style. The Folders tab switches to
    // the phone's folders (Camera, Downloads, …); opening
    // one shows only its photos, and Back returns to the
    // folder list.
    var tab by remember { mutableStateOf(0) }
    var folderOpen by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var selectedPhotos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    BackHandler(enabled = folderOpen) { folderOpen = false }
    BackHandler(enabled = selectedPhotos.isNotEmpty()) { selectedPhotos = emptyList() }
    val folders = remember(photos) {
        photos.groupBy { it.bucket.ifBlank { "Other" } }
            .map { (name, items) -> MediaFolder(name, items.size, items.first().uri) }
    }
    val visiblePhotos = if (tab == 0 || selectedFolder == null) {
        photos
    } else {
        photos.filter { it.bucket.ifBlank { "Other" } == selectedFolder }
    }
    LaunchedEffect(granted) {
        if (granted) com.example.app.data.local.DeviceMediaCache.warmUp(context, forcePhotos = true)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            ManagerHeader(
                title = if (folderOpen) selectedFolder ?: "Photos" else "Photos",
                onBack = { if (folderOpen) folderOpen = false else onBack() },
                topInset = topInset,
            )
            if (granted && !folderOpen) {
                ManagerTabs(tab = tab, onTab = { tab = it })
            }
            // weight(1f): the grid takes only the space left,
            // so the Preview | Send bar below stays on screen.
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !granted -> PermissionGate(video = false, onAllow = request)
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    photos.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyIllustration(Icons.Outlined.Image, "No photos found", "Photos on this phone will appear here.")
                    }
                    tab == 1 && !folderOpen -> LazyColumn(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(folders, key = { it.name }) { folder ->
                            MediaFolderRow(
                                name = folder.name,
                                count = folder.count,
                                countLabel = "photos",
                                cover = {
                                    AsyncImage(
                                        model = folder.coverUri,
                                        contentDescription = folder.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                },
                            ) { selectedFolder = folder.name; folderOpen = true }
                        }
                    }
                    else -> LazyVerticalGrid(
                        GridCells.Fixed(3),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(visiblePhotos, key = { it.uri.toString() }) { photo ->
                            val selectionIndex = selectedPhotos.indexOf(photo.uri)
                            Box(
                                Modifier.aspectRatio(1f).clip(RoundedCornerShape(AppDimens.RadiusMd.scaled()))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .then(
                                        if (selectionIndex >= 0) {
                                            Modifier.border(3.dp, AppColors.Primary, RoundedCornerShape(AppDimens.RadiusMd.scaled()))
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickableScale(0.96f) {
                                        if (onSendSelected == null) {
                                            onPick(photo.uri)
                                        } else {
                                            selectedPhotos = if (selectionIndex >= 0) {
                                                selectedPhotos - photo.uri
                                            } else {
                                                selectedPhotos + photo.uri
                                            }
                                        }
                                    },
                            ) {
                                AsyncImage(
                                    model = photo.uri,
                                    contentDescription = photo.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (selectionIndex >= 0) {
                                    Box(
                                        Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp)
                                            .clip(CircleShape).background(AppColors.Primary),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "${selectionIndex + 1}",
                                            color = Color.White,
                                            fontSize = AppDimens.TextCaption.scaled(),
                                            fontWeight = FontWeight.W700,
                                        )
                                    }
                                }
                                if (photo.name.lowercase().endsWith(".gif")) {
                                    Box(
                                        Modifier.align(Alignment.BottomStart).padding(5.dp)
                                            .clip(RoundedCornerShape(AppDimens.RadiusPill)).background(Color.Black.copy(alpha = 0.65f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text("GIF", color = Color.White, fontSize = AppDimens.TextCaption.scaled(), fontWeight = FontWeight.W700)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (onSendSelected != null && selectedPhotos.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val previewEnabled = selectedPhotos.size == 1
                    Box(
                        Modifier.weight(1f).height(50.dp)
                            .clip(RoundedCornerShape(AppDimens.RadiusPill))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickableScale(0.97f) { if (previewEnabled) onPick(selectedPhotos.first()) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Preview",
                            fontSize = AppDimens.TextBody.scaled(),
                            fontWeight = FontWeight.W700,
                            color = if (previewEnabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            },
                        )
                    }
                    Box(
                        Modifier.weight(1f).height(50.dp)
                            .clip(RoundedCornerShape(AppDimens.RadiusPill))
                            .background(AppColors.Primary)
                            .clickableScale(0.97f) { onSendSelected(selectedPhotos) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(Icons.AutoMirrored.Outlined.Send, null, tint = Color.White, modifier = Modifier.size(19.dp))
                            Text(
                                if (selectedPhotos.size > 1) "Send (${selectedPhotos.size})" else "Send",
                                color = Color.White,
                                fontSize = AppDimens.TextBody.scaled(),
                                fontWeight = FontWeight.W700,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Photo editor: crop + markup + rotate
// ---------------------------------------------------------------------------

private data class MarkupStroke(val points: List<Offset>, val color: Color, val widthFraction: Float)

private enum class EditorMode { CROP, DRAW }

private val MarkupColors = listOf(
    Color(0xFFE53935), Color(0xFF0079FF), Color(0xFF2ECC71),
    Color(0xFFF59114), Color(0xFF913CC0), Color.White, Color.Black,
)

@Composable
fun PhotoEditorScreen(uri: Uri, onBack: () -> Unit, onSend: (ByteArray, String) -> Unit, confirmLabel: String? = null, squareCrop: Boolean = false, topInset: Boolean = false) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(uri) { mutableStateOf(false) }
    var rotation by remember { mutableIntStateOf(0) }
    // Draw is the default tool (v3.14.6) — most previews are
    // for marking up, not cropping. Square profile/group
    // photos still open on Crop.
    var mode by remember { mutableStateOf(if (squareCrop) EditorMode.CROP else EditorMode.DRAW) }
    // Crop rectangle in fractions of the displayed (rotated) image.
    var cropL by remember { mutableFloatStateOf(0.08f) }
    var cropT by remember { mutableFloatStateOf(0.08f) }
    var cropR by remember { mutableFloatStateOf(0.92f) }
    var cropB by remember { mutableFloatStateOf(0.92f) }
    var strokes by remember { mutableStateOf<List<MarkupStroke>>(emptyList()) }
    var currentStroke by remember { mutableStateOf<MarkupStroke?>(null) }
    var drawColor by remember { mutableStateOf(MarkupColors[0]) }
    var sending by remember { mutableStateOf(false) }

    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            }.getOrNull()
        }
        if (bitmap == null) loadFailed = true
    }

    val rotated = remember(bitmap, rotation) {
        bitmap?.let { bmp ->
            if (rotation == 0) bmp else {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            }
        }
    }

    // Square mode (profile/group photo): the frame starts as
    // the largest centred square and stays square — corners
    // only resize it, dragging inside moves it.
    LaunchedEffect(rotated, squareCrop) {
        val bmp = rotated ?: return@LaunchedEffect
        if (!squareCrop) return@LaunchedEffect
        val side = min(bmp.width, bmp.height).toFloat()
        val fx = side / bmp.width
        val fy = side / bmp.height
        cropL = (1f - fx) / 2f
        cropT = (1f - fy) / 2f
        cropR = cropL + fx
        cropB = cropT + fy
    }

    Surface(Modifier.fillMaxSize(), color = Color.Black) {
        Column(Modifier.fillMaxSize()) {
            Row(
                (if (topInset) Modifier.statusBarsPadding() else Modifier)
                    .fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(40.dp).pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.9f),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", Modifier.size(AppDimens.IconLg.scaled()), tint = Color.White)
                }
                Text("Edit photo", fontSize = AppDimens.TextTitle.scaled(), fontWeight = FontWeight.W700, color = Color.White, modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { rotation = (rotation + 90) % 360 },
                    modifier = Modifier.size(40.dp).pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.9f),
                ) {
                    Icon(Icons.Outlined.RotateRight, "Rotate", Modifier.size(AppDimens.IconLg.scaled()), tint = Color.White)
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    loadFailed -> Text("Could not open this photo.", color = Color.White, fontSize = AppDimens.TextBody.scaled())
                    rotated == null -> CircularProgressIndicator(color = Color.White)
                    else -> {
                        val bmp = rotated
                        val aspect = bmp.width.toFloat() / bmp.height.toFloat()
                        BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
                            val density = LocalDensity.current
                            val maxW = constraints.maxWidth.toFloat()
                            val maxH = constraints.maxHeight.toFloat()
                            val boxW = min(maxW, maxH * aspect)
                            val boxH = boxW / aspect
                            Box(
                                Modifier.size(with(density) { boxW.toDp() }, with(density) { boxH.toDp() })
                                    .pointerInput(mode, rotation) {
                                        var dragTarget = -1 // 0..3 corners, 4 move, 5 draw
                                        var last = Offset.Zero
                                        detectDragGestures(
                                            onDragStart = { pos ->
                                                last = pos
                                                val fx = pos.x / size.width
                                                val fy = pos.y / size.height
                                                if (!squareCrop && mode == EditorMode.DRAW) {
                                                    dragTarget = 5
                                                    currentStroke = MarkupStroke(listOf(Offset(fx, fy)), drawColor, 0.012f)
                                                } else {
                                                    val corners = listOf(
                                                        Offset(cropL, cropT), Offset(cropR, cropT),
                                                        Offset(cropL, cropB), Offset(cropR, cropB),
                                                    )
                                                    val hit = corners.indexOfFirst { c ->
                                                        kotlin.math.abs(c.x - fx) < 0.09f && kotlin.math.abs(c.y - fy) < 0.09f
                                                    }
                                                    dragTarget = when {
                                                        hit >= 0 -> hit
                                                        fx in cropL..cropR && fy in cropT..cropB -> 4
                                                        else -> -1
                                                    }
                                                }
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val pos = change.position
                                                val dx = (pos.x - last.x) / size.width
                                                val dy = (pos.y - last.y) / size.height
                                                last = pos
                                                when (dragTarget) {
                                                    5 -> currentStroke = currentStroke?.let {
                                                        it.copy(points = it.points + Offset(pos.x / size.width, pos.y / size.height))
                                                    }
                                                    0, 1, 2, 3 -> if (squareCrop) {
                                                        // Resize around the opposite
                                                        // corner, square in pixels:
                                                        // the side follows the
                                                        // farther of the pointer's
                                                        // two axis distances.
                                                        val ox = if (dragTarget == 0 || dragTarget == 2) cropR * size.width else cropL * size.width
                                                        val oy = if (dragTarget == 0 || dragTarget == 1) cropB * size.height else cropT * size.height
                                                        val maxSideX = if (dragTarget == 0 || dragTarget == 2) ox else size.width - ox
                                                        val maxSideY = if (dragTarget == 0 || dragTarget == 1) oy else size.height - oy
                                                        val side = max(
                                                            kotlin.math.abs(pos.x - ox),
                                                            kotlin.math.abs(pos.y - oy),
                                                        ).coerceIn(0.12f * min(size.width, size.height), min(maxSideX, maxSideY))
                                                        val fx = side / size.width
                                                        val fy = side / size.height
                                                        when (dragTarget) {
                                                            0 -> { cropL = cropR - fx; cropT = cropB - fy }
                                                            1 -> { cropR = cropL + fx; cropT = cropB - fy }
                                                            2 -> { cropL = cropR - fx; cropB = cropT + fy }
                                                            else -> { cropR = cropL + fx; cropB = cropT + fy }
                                                        }
                                                    } else when (dragTarget) {
                                                        0 -> { cropL = (cropL + dx).coerceIn(0f, cropR - 0.08f); cropT = (cropT + dy).coerceIn(0f, cropB - 0.08f) }
                                                        1 -> { cropR = (cropR + dx).coerceIn(cropL + 0.08f, 1f); cropT = (cropT + dy).coerceIn(0f, cropB - 0.08f) }
                                                        2 -> { cropL = (cropL + dx).coerceIn(0f, cropR - 0.08f); cropB = (cropB + dy).coerceIn(cropT + 0.08f, 1f) }
                                                        else -> { cropR = (cropR + dx).coerceIn(cropL + 0.08f, 1f); cropB = (cropB + dy).coerceIn(cropT + 0.08f, 1f) }
                                                    }
                                                    4 -> {
                                                        val w = cropR - cropL
                                                        val h = cropB - cropT
                                                        cropL = (cropL + dx).coerceIn(0f, 1f - w)
                                                        cropT = (cropT + dy).coerceIn(0f, 1f - h)
                                                        cropR = cropL + w
                                                        cropB = cropT + h
                                                    }
                                                }
                                            },
                                            onDragEnd = {
                                                if (dragTarget == 5) {
                                                    currentStroke?.let { strokes = strokes + it }
                                                    currentStroke = null
                                                }
                                                dragTarget = -1
                                            },
                                            onDragCancel = { currentStroke = null; dragTarget = -1 },
                                        )
                                    },
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Photo being edited",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Canvas(Modifier.fillMaxSize()) {
                                    val w = size.width
                                    val h = size.height
                                    if (mode == EditorMode.CROP) {
                                        val dim = Color.Black.copy(alpha = 0.55f)
                                        drawRect(dim, Offset(0f, 0f), Size(w, cropT * h))
                                        drawRect(dim, Offset(0f, cropB * h), Size(w, h - cropB * h))
                                        drawRect(dim, Offset(0f, cropT * h), Size(cropL * w, (cropB - cropT) * h))
                                        drawRect(dim, Offset(cropR * w, cropT * h), Size(w - cropR * w, (cropB - cropT) * h))
                                        drawRect(
                                            Color.White,
                                            Offset(cropL * w, cropT * h),
                                            Size((cropR - cropL) * w, (cropB - cropT) * h),
                                            style = Stroke(width = 2.5f),
                                        )
                                        val handle = 9f
                                        listOf(
                                            Offset(cropL * w, cropT * h), Offset(cropR * w, cropT * h),
                                            Offset(cropL * w, cropB * h), Offset(cropR * w, cropB * h),
                                        ).forEach { c -> drawCircle(Color.White, handle, c) }
                                    }
                                    (strokes + listOfNotNull(currentStroke)).forEach { stroke ->
                                        if (stroke.points.size == 1) {
                                            drawCircle(stroke.color, stroke.widthFraction * w / 2f, Offset(stroke.points[0].x * w, stroke.points[0].y * h))
                                        } else {
                                            val path = Path().apply {
                                                moveTo(stroke.points.first().x * w, stroke.points.first().y * h)
                                                stroke.points.drop(1).forEach { lineTo(it.x * w, it.y * h) }
                                            }
                                            drawPath(path, stroke.color, style = Stroke(width = stroke.widthFraction * w, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom toolbar: mode toggle, colours (draw mode), undo, send.
            Column(
                Modifier.fillMaxWidth().background(AppColors.DarkBackground).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!squareCrop && mode == EditorMode.DRAW) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        MarkupColors.forEach { c ->
                            Box(
                                Modifier.size(30.dp).clip(CircleShape).background(c)
                                    .border(if (drawColor == c) 1.5.dp else 0.5.dp, if (drawColor == c) AppColors.Primary else Color.White.copy(alpha = 0.4f), CircleShape)
                                    .clickable { drawColor = c },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = { if (strokes.isNotEmpty()) strokes = strokes.dropLast(1) },
                            modifier = Modifier.size(42.dp),
                        ) {
                            Icon(Icons.Outlined.Undo, "Undo markup", Modifier.size(AppDimens.IconLg.scaled()), tint = Color.White)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Square mode has no mode switch: the square
                    // frame is always there, ready to resize.
                    if (!squareCrop) {
                        EditorModeButton("Crop", Icons.Outlined.Crop, mode == EditorMode.CROP) { mode = EditorMode.CROP }
                        EditorModeButton("Draw", Icons.Outlined.Draw, mode == EditorMode.DRAW) { mode = EditorMode.DRAW }
                        Spacer(Modifier.weight(1f))
                    }
                    // Confirm: a labelled pill when the editor
                    // is setting something (profile photo,
                    // story), the plain send circle in chat.
                    val confirm: () -> Unit = {
                        val bmp = rotated
                        if (bmp != null && !sending) {
                            sending = true
                            Thread {
                                val bytes = if (squareCrop) {
                                    renderSquareWebp(bmp, cropL, cropT, cropR, cropB)
                                } else {
                                    renderEditedPhoto(bmp, cropL, cropT, cropR, cropB, strokes)
                                }
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    sending = false
                                    if (bytes != null) {
                                        onSend(bytes, "photo_${System.currentTimeMillis()}.${if (squareCrop) "webp" else "jpg"}")
                                    } else TabutToast.show("Could not prepare this photo.")
                                }
                            }.start()
                        }
                    }
                    if (confirmLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(AppDimens.RadiusPill),
                            color = AppColors.Primary,
                            modifier = Modifier
                                .then(if (squareCrop) Modifier.weight(1f) else Modifier)
                                .clickableScale(0.95f) { confirm() },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                if (sending) {
                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                } else {
                                    Icon(Icons.Rounded.Check, null, Modifier.size(19.dp), tint = Color.White)
                                }
                                Text(
                                    confirmLabel,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.W700,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    } else {
                        Box(
                            Modifier.size(AppDimens.FabSize.scaled()).clip(CircleShape).background(AppColors.Primary)
                                .clickableScale(0.92f) { confirm() },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (sending) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                            else Icon(Icons.AutoMirrored.Outlined.Send, "Send photo", Modifier.size(26.dp), tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorModeButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) AppColors.Primary else AppColors.DarkSurface,
        shape = RoundedCornerShape(AppDimens.RadiusPill),
        modifier = Modifier.clickableScale(0.94f, onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(icon, label, Modifier.size(19.dp), tint = Color.White)
            Text(label, color = Color.White, fontSize = AppDimens.TextBody.scaled(), fontWeight = FontWeight.W600)
        }
    }
}

/**
 * Square-crops the rotated bitmap to the frame, scales it
 * down to at most 512×512, and returns WebP bytes — the
 * profile/group photo format.
 */
private fun renderSquareWebp(
    bmp: Bitmap,
    cropL: Float, cropT: Float, cropR: Float, cropB: Float,
): ByteArray? = runCatching {
    val x = (cropL * bmp.width).toInt().coerceIn(0, bmp.width - 1)
    val y = (cropT * bmp.height).toInt().coerceIn(0, bmp.height - 1)
    val side = min(
        ((cropR - cropL) * bmp.width).toInt(),
        ((cropB - cropT) * bmp.height).toInt(),
    ).coerceIn(1, min(bmp.width - x, bmp.height - y))
    var out = Bitmap.createBitmap(bmp, x, y, side, side)
    if (side > 512) {
        out = Bitmap.createScaledBitmap(out, 512, 512, true)
    }
    val format = if (android.os.Build.VERSION.SDK_INT >= 30) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
    }
    ByteArrayOutputStream().also { out.compress(format, 90, it) }.toByteArray()
}.getOrNull()

/** Applies crop + markup strokes to the rotated bitmap; returns JPEG bytes. */
private fun renderEditedPhoto(
    bmp: Bitmap,
    cropL: Float, cropT: Float, cropR: Float, cropB: Float,
    strokes: List<MarkupStroke>,
): ByteArray? = runCatching {
    val x = (cropL * bmp.width).toInt().coerceIn(0, bmp.width - 1)
    val y = (cropT * bmp.height).toInt().coerceIn(0, bmp.height - 1)
    val w = ((cropR - cropL) * bmp.width).toInt().coerceIn(1, bmp.width - x)
    val h = ((cropB - cropT) * bmp.height).toInt().coerceIn(1, bmp.height - y)
    val out = Bitmap.createBitmap(bmp, x, y, w, h).copy(Bitmap.Config.ARGB_8888, true)
    if (strokes.isNotEmpty()) {
        val canvas = android.graphics.Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        strokes.forEach { stroke ->
            paint.color = android.graphics.Color.argb(
                (stroke.color.alpha * 255).toInt(),
                (stroke.color.red * 255).toInt(),
                (stroke.color.green * 255).toInt(),
                (stroke.color.blue * 255).toInt(),
            )
            paint.strokeWidth = stroke.widthFraction * bmp.width
            // Stroke points are fractions of the full image; shift into crop space.
            val pts = stroke.points.map { Offset((it.x * bmp.width) - x, (it.y * bmp.height) - y) }
            if (pts.size == 1) {
                canvas.drawCircle(pts[0].x, pts[0].y, paint.strokeWidth / 2f, paint.apply { style = android.graphics.Paint.Style.FILL })
                paint.style = android.graphics.Paint.Style.STROKE
            } else {
                val path = android.graphics.Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                }
                canvas.drawPath(path, paint)
            }
        }
    }
    ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
}.getOrNull()

// ---------------------------------------------------------------------------
// Video manager: gallery grid -> preview -> send
// ---------------------------------------------------------------------------


@Composable
fun VideoManagerScreen(onBack: () -> Unit, onSend: (Uri) -> Unit, topInset: Boolean = false) {
    val context = LocalContext.current
    val (granted, request) = rememberMediaPermission(video = true)
    val videos by com.example.app.data.local.DeviceMediaCache.videos.collectAsState()
    val scanning by com.example.app.data.local.DeviceMediaCache.scanningVideos.collectAsState()
    val loading = scanning && videos.isEmpty()
    var preview by remember { mutableStateOf<GalleryVideo?>(null) }
    // Recent first, like the photo manager: newest videos
    // on open, folders behind the Folders tab.
    var tab by remember { mutableStateOf(0) }
    var folderOpen by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = folderOpen && preview == null) { folderOpen = false }
    val folders = remember(videos) {
        videos.groupBy { it.bucket.ifBlank { "Other" } }
            .map { (name, items) -> MediaFolder(name, items.size, items.first().uri) }
    }
    val visibleVideos = if (tab == 0 || selectedFolder == null) {
        videos
    } else {
        videos.filter { it.bucket.ifBlank { "Other" } == selectedFolder }
    }

    LaunchedEffect(granted) {
        if (granted) com.example.app.data.local.DeviceMediaCache.warmUp(context, forceVideos = true)
    }

    preview?.let { video ->
        VideoPreviewScreen(video, onBack = { preview = null }, onSend = { onSend(video.uri) }, topInset = topInset)
        return
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            ManagerHeader(
                title = if (folderOpen) selectedFolder ?: "Videos" else "Videos",
                onBack = { if (folderOpen) folderOpen = false else onBack() },
                topInset = topInset,
            )
            if (granted && !folderOpen) {
                ManagerTabs(tab = tab, onTab = { tab = it })
            }
            // weight(1f): the grid takes only the space left
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !granted -> PermissionGate(video = true, onAllow = request)
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    videos.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyIllustration(Icons.Outlined.Videocam, "No videos found", "Videos on this phone will appear here.")
                    }
                    tab == 1 && !folderOpen -> LazyColumn(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(folders, key = { it.name }) { folder ->
                            MediaFolderRow(
                                name = folder.name,
                                count = folder.count,
                                countLabel = "videos",
                                cover = { VideoThumbnail(folder.coverUri, Modifier.fillMaxSize()) },
                            ) { selectedFolder = folder.name; folderOpen = true }
                        }
                    }
                    else -> LazyVerticalGrid(
                        GridCells.Fixed(3),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(visibleVideos, key = { it.uri.toString() }) { video ->
                            Box(
                                Modifier.aspectRatio(1f).clip(RoundedCornerShape(AppDimens.RadiusMd.scaled()))
                                    .background(Color.Black)
                                    .clickableScale(0.96f) { preview = video },
                            ) {
                                VideoThumbnail(video.uri, Modifier.fillMaxSize())
                                Box(
                                    Modifier.align(Alignment.BottomStart).padding(6.dp)
                                        .clip(RoundedCornerShape(AppDimens.RadiusPill)).background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(formatDuration(video.durationMs), color = Color.White, fontSize = AppDimens.TextCaption.scaled(), fontWeight = FontWeight.W600)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoThumbnail(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(uri, android.util.Size(320, 320), null)
                } else {
                    val retriever = MediaMetadataRetriever()
                    retriever.setDataSource(context, uri)
                    val frame = retriever.getFrameAtTime(0)
                    retriever.release()
                    frame
                }
            }.getOrNull()
        }
    }
    val bmp = thumb
    if (bmp != null) {
        Image(bmp.asImageBitmap(), "Video thumbnail", modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Videocam, null, Modifier.size(30.dp), tint = Color.White.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun VideoPreviewScreen(video: GalleryVideo, onBack: () -> Unit, onSend: () -> Unit, topInset: Boolean = false) {
    var playing by remember { mutableStateOf(true) }
    var videoView by remember { mutableStateOf<VideoView?>(null) }
    Surface(Modifier.fillMaxSize(), color = Color.Black) {
        Column(Modifier.fillMaxSize()) {
            Row(
                (if (topInset) Modifier.statusBarsPadding() else Modifier)
                    .fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(40.dp).pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.9f),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", Modifier.size(AppDimens.IconLg.scaled()), tint = Color.White)
                }
                Text(video.name, fontSize = AppDimens.TextBody.scaled(), fontWeight = FontWeight.W600, color = Color.White, maxLines = 1)
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().clickable {
                    val vv = videoView ?: return@clickable
                    if (vv.isPlaying) { vv.pause(); playing = false } else { vv.start(); playing = true }
                },
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoURI(video.uri)
                            setOnPreparedListener { it.isLooping = true; start() }
                            videoView = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (!playing) {
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.PlayArrow, "Play", Modifier.size(38.dp), tint = Color.White)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().background(AppColors.DarkBackground).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(formatDuration(video.durationMs), color = Color.White, fontSize = AppDimens.TextBody.scaled(), fontWeight = FontWeight.W600)
                Spacer(Modifier.weight(1f))
                PillButton("Send video", { onSend() }, Modifier.fillMaxWidth(0.45f))
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).toInt()
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
