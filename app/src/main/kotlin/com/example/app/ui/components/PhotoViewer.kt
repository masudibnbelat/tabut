package com.example.app.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.app.ui.theme.TabutColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen profile / group photo viewer. Tapping a big
 * profile picture opens this: the decrypted photo (or the
 * built-in illustration when there is no photo) fills the
 * screen, pinch zooms, double-tap toggles zoom, and Save
 * writes the picture to the gallery (Pictures/Tabut).
 */
@Composable
fun ProfilePhotoViewer(username: String, name: String, kind: String? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository by PhotoLoader.repository.collectAsState()
    var bitmap by remember(username, kind) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(username, kind) { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(username, kind, repository) {
        loading = true
        val repo = repository
        var loaded: Bitmap? = if (repo != null && username.isNotBlank()) {
            if (kind == "group") repo.loadGroupPhotoBitmap(username, 1600) else repo.loadAvatarBitmap(username, 1600)
        } else null
        if (loaded == null) {
            // No photo (or its key has not arrived): show the
            // same built-in illustration the avatar shows.
            loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val index = builtInAvatarIndex(if (username.isBlank()) name else username, kind)
                    val asset = "avatars_webp/avatar_${index.toString().padStart(2, '0')}.webp"
                    context.assets.open(asset).use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }
        }
        bitmap = loaded
        loading = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                scale = (scale * zoomChange).coerceIn(1f, 5f)
                offset = if (scale <= 1f) Offset.Zero else offset + panChange
            }
            val photo = bitmap
            when {
                photo != null -> Image(
                    photo.asImageBitmap(),
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                        .transformable(transformState)
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            })
                        },
                    contentScale = ContentScale.Fit,
                )
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                else -> Text("Photo unavailable", color = Color.White, modifier = Modifier.align(Alignment.Center))
            }

            // Top bar: close on the left, Save on the right.
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))
                        .clickableScale(0.92f) { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Close, "Close", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    color = TabutColors.Blue,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.clickableScale(0.95f) {
                        val toSave = bitmap
                        if (toSave != null && !saving) {
                            saving = true
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { saveBitmapToGallery(context, toSave, name) }
                                saving = false
                                TabutToast.show(if (ok) "Saved to Pictures/Tabut" else "Could not save photo")
                            }
                        }
                    },
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Download, "Save photo", tint = Color.White, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.size(7.dp))
                        Text(if (saving) "Saving…" else "Save", color = Color.White, fontWeight = FontWeight.W700, fontSize = 15.sp)
                    }
                }
            }

            // Whose picture this is, along the bottom.
            Text(
                name,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.W700,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 22.dp),
            )
        }
    }
}

/** Writes [bitmap] as a JPEG into Pictures/Tabut so it shows
 * up in the gallery. Returns false when the write failed. */
private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, displayName: String): Boolean {
    val safe = displayName.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.ifBlank { "photo" }
    val fileName = "Tabut_${safe}_${System.currentTimeMillis()}.jpg"
    return runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Tabut")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) } ?: return false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            true
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Tabut").apply { mkdirs() }
            val file = File(dir, fileName)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
            true
        }
    }.getOrDefault(false)
}
