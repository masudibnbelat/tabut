package com.example.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.QrCodes
import com.example.app.ui.components.TabutLogo
import com.example.app.ui.components.pressScale
import com.example.app.ui.theme.AppColors
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.screenWidthPercent
import com.example.app.ui.theme.scaled
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * QR scanner with a centred square camera window on the themed background.
 * All sizes come from AppDimens / screen percentages, all colours from the
 * theme (AppColors via MaterialTheme), so the screen follows light/dark.
 */
@Composable
fun QrScanScreen(
    onBack: () -> Unit,
    onResult: (String) -> Unit,
    title: String = "Scan QR code",
    accept: ((String) -> Boolean)? = null,
    invalidMessage: String = "That QR code is not a Tabut invite.",
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var message by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (!granted) message = "Camera permission is required to scan a QR code."
    }

    val colors = MaterialTheme.colorScheme
    val windowSize = screenWidthPercent(80f)

    Box(
        Modifier.fillMaxSize().background(colors.background),
    ) {
        // Faint logo watermark on the background area.
        TabutLogo(
            Modifier
                .align(Alignment.Center)
                .size(screenWidthPercent(58f))
                .alpha(0.06f),
        )

        Column(
            Modifier.fillMaxSize().statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 18.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(46.dp).pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.9f),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", Modifier.size(AppDimens.IconLg.scaled()))
                }
                Text(
                    title,
                    fontSize = AppDimens.TextTitle.scaled(),
                    fontWeight = FontWeight.W700,
                    color = colors.onBackground,
                )
            }

            Spacer(Modifier.weight(1f))

            if (hasPermission) {
                // Centred square camera window.
                Box(
                    Modifier
                        .size(windowSize)
                        .clip(RoundedCornerShape(AppDimens.Radius2xl.scaled()))
                        .background(colors.surfaceVariant),
                ) {
                    CameraPreview { text ->
                        val valid = accept?.invoke(text) ?: (QrCodes.parseUser(text) != null || QrCodes.parseGroupInvite(text) != null)
                        if (valid) onResult(text) else message = invalidMessage
                        valid
                    }
                    ScanCorners(Modifier.fillMaxSize())
                }

                Spacer(Modifier.height(20.dp))
                Text(
                    "Point the camera at a Tabut QR code",
                    fontSize = AppDimens.TextBody.scaled(),
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
                message?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        it,
                        fontSize = AppDimens.TextBody.scaled(),
                        color = colors.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(
                        Icons.Outlined.PhotoCamera,
                        null,
                        Modifier.size(AppDimens.IconXl.scaled()),
                        tint = AppColors.Primary,
                    )
                    Text(
                        "Allow camera access to scan a Tabut invite QR code.",
                        fontSize = AppDimens.TextBody.scaled(),
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    PillButton("Allow camera", { launcher.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth(0.7f))
                    message?.let {
                        Text(it, fontSize = AppDimens.TextBody.scaled(), color = colors.error, textAlign = TextAlign.Center)
                    }
                }
            }

            Spacer(Modifier.weight(1.2f))

            // Small watermark at the bottom.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.alpha(0.35f).navigationBarsPadding().padding(bottom = 26.dp),
            ) {
                TabutLogo(Modifier.size(22.dp))
                Text(
                    "Tabut",
                    fontSize = AppDimens.TextBody.scaled(),
                    fontWeight = FontWeight.W700,
                    color = colors.onBackground,
                )
            }
        }
    }
}

/** Blue corner brackets + a slowly sweeping scan line over the camera window. */
@Composable
private fun ScanCorners(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "scanLine")
    val sweep by transition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanSweep",
    )
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val arm = w * 0.16f
        val inset = w * 0.045f
        val stroke = w * 0.014f
        val color = AppColors.Primary
        // Four corner brackets.
        drawLine(color, Offset(inset, inset + arm), Offset(inset, inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(inset, inset), Offset(inset + arm, inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - inset - arm, inset), Offset(w - inset, inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - inset, inset), Offset(w - inset, inset + arm), stroke, StrokeCap.Round)
        drawLine(color, Offset(inset, h - inset - arm), Offset(inset, h - inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(inset, h - inset), Offset(inset + arm, h - inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - inset - arm, h - inset), Offset(w - inset, h - inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - inset, h - inset - arm), Offset(w - inset, h - inset), stroke, StrokeCap.Round)
        // Sweeping scan line.
        drawLine(
            color.copy(alpha = 0.55f),
            Offset(inset + arm * 0.4f, h * sweep),
            Offset(w - inset - arm * 0.4f, h * sweep),
            stroke * 0.7f,
            StrokeCap.Round,
        )
    }
}

@Composable
private fun CameraPreview(onDecoded: (String) -> Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val handled = remember { AtomicBoolean(false) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        providerFuture.addListener({
            try {
                provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
                val reader = MultiFormatReader().apply { setHints(hints) }
                analysis.setAnalyzer(executor) { image ->
                    try {
                        if (!handled.get()) {
                            val data = luminance(image)
                            val source = PlanarYUVLuminanceSource(data, image.width, image.height, 0, 0, image.width, image.height, false)
                            val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
                            if (!handled.get()) {
                                previewView.post { if (onDecoded(result.text)) handled.set(true) }
                            }
                        }
                    } catch (_: Exception) {
                        // No QR in this frame.
                    } finally {
                        image.close()
                    }
                }
                provider?.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (_: Exception) {
                previewView.post { onDecoded("") }
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            provider?.unbindAll()
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

private fun luminance(image: ImageProxy): ByteArray {
    val plane = image.planes[0]
    val buffer = plane.buffer
    val width = image.width
    val height = image.height
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val out = ByteArray(width * height)
    for (y in 0 until height) {
        val rowStart = y * rowStride
        for (x in 0 until width) {
            out[y * width + x] = buffer.get(rowStart + x * pixelStride)
        }
    }
    return out
}
