package com.example.app.ui.screens

import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.app.ui.components.TabutToast
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.TabutColors
import java.io.File

/**
 * Tabut's own camera — the phone's default camera app is never
 * opened. Full-screen preview with tap-to-focus, pinch zoom,
 * flash modes and front/back switching; a captured photo goes
 * straight to the caller's next step (photo editor / avatar).
 */
@Composable
fun CameraScreen(
    onBack: () -> Unit,
    onCaptured: (File) -> Unit,
    onOpenGallery: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Opening the camera closes the keyboard: it used to
    // stay up over the bottom half of the preview when the
    // camera was opened from the composer (v4.2.3).
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    LaunchedEffect(Unit) {
        focusManager.clearFocus()
        androidx.core.view.ViewCompat.getWindowInsetsController(view)
            ?.hide(androidx.core.view.WindowInsetsCompat.Type.ime())
    }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var capturing by remember { mutableStateOf(false) }
    var flashOverlay by remember { mutableStateOf(false) }
    var bindError by remember { mutableStateOf<String?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    var camera by remember { mutableStateOf<Camera?>(null) }

    LaunchedEffect(lensFacing) {
        bindError = null
        zoomRatio = 1f
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                provider.unbindAll()
                camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            }.onFailure { bindError = it.message ?: "Camera could not start." }
        }, ContextCompat.getMainExecutor(context))
    }
    LaunchedEffect(flashMode) { imageCapture.flashMode = flashMode }
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            kotlinx.coroutines.delay(700)
            focusPoint = null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    fun capture() {
        if (capturing) return
        capturing = true
        val file = File(context.cacheDir, "camera_${System.currentTimeMillis()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        imageCapture.takePicture(
            options,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    capturing = false
                    flashOverlay = true
                    onCaptured(file)
                }

                override fun onError(exception: ImageCaptureException) {
                    capturing = false
                    TabutToast.show("Could not take the photo. Try again.")
                }
            },
        )
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
                .pointerInput(camera) {
                    detectTapGestures { offset ->
                        focusPoint = offset
                        val cam = camera ?: return@detectTapGestures
                        val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                        cam.cameraControl.startFocusAndMetering(
                            FocusMeteringAction.Builder(point).build(),
                        )
                    }
                }
                .pointerInput(camera) {
                    detectTransformGestures { _, _, zoom, _ ->
                        val cam = camera ?: return@detectTransformGestures
                        val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
                        zoomRatio = (zoomRatio * zoom).coerceIn(1f, maxZoom)
                        cam.cameraControl.setZoomRatio(zoomRatio)
                    }
                },
        )

        // Tap-to-focus ring.
        focusPoint?.let { point ->
            Box(
                Modifier
                    .padding(start = with(androidx.compose.ui.platform.LocalDensity.current) { point.x.toDp() } - 32.dp, top = with(androidx.compose.ui.platform.LocalDensity.current) { point.y.toDp() } - 32.dp)
                    .size(64.dp)
                    .border(1.5.dp, Color.White, RoundedCornerShape(8.dp)),
            )
        }

        if (bindError != null) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Camera could not start", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.W700)
                Text(bindError!!, color = Color(0xFFC7C7CC), fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                Surface(
                    color = TabutColors.Blue,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.padding(top = 18.dp).clickableScale(0.96f) { onBack() },
                ) {
                    Text("Close", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp))
                }
            }
        }

        // Top controls: close + flash.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CameraGlassButton(Icons.Outlined.Close, "Close camera") { onBack() }
            Spacer(Modifier.weight(1f))
            if (zoomRatio > 1.05f) {
                Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.45f)) {
                    Text(
                        String.format(java.util.Locale.US, "%.1f×", zoomRatio),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.W700,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.size(10.dp))
            }
            CameraGlassButton(
                icon = when (flashMode) {
                    ImageCapture.FLASH_MODE_ON -> Icons.Outlined.FlashOn
                    ImageCapture.FLASH_MODE_AUTO -> Icons.Outlined.FlashAuto
                    else -> Icons.Outlined.FlashOff
                },
                label = "Flash",
            ) {
                flashMode = when (flashMode) {
                    ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                    ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                    else -> ImageCapture.FLASH_MODE_OFF
                }
            }
        }

        // Bottom controls: gallery, capture, flip.
        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (onOpenGallery != null) {
                CameraGlassButton(Icons.Outlined.PhotoLibrary, "Open photos", size = 52.dp) { onOpenGallery() }
            } else {
                Spacer(Modifier.size(52.dp))
            }
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(78.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                        .clickableScale(0.92f) { capture() },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(62.dp).clip(CircleShape).background(Color.White))
                }
                if (capturing) CircularProgressIndicator(Modifier.size(34.dp), color = TabutColors.Blue, strokeWidth = 3.dp)
            }
            CameraGlassButton(Icons.Rounded.Cameraswitch, "Switch camera", size = 52.dp) {
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
            }
        }

        // Shutter flash.
        AnimatedVisibility(visible = flashOverlay, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.White))
        }
        LaunchedEffect(flashOverlay) {
            if (flashOverlay) {
                kotlinx.coroutines.delay(120)
                flashOverlay = false
            }
        }
    }
}

@Composable
private fun CameraGlassButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            .clickableScale(0.9f) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(23.dp), tint = Color.White)
    }
}
