package com.example.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AutoFixNormal
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.TabutColors
import java.io.ByteArrayOutputStream

private data class DrawStroke(val points: List<Offset>, val color: Int, val width: Float)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawingScreen(onBack: () -> Unit, onSend: (ByteArray) -> Unit) {
    val widthPx = 1080
    val heightPx = 1440
    val bitmap = remember { Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888) }
    var strokes by remember { mutableStateOf(listOf<DrawStroke>()) }
    var redo by remember { mutableStateOf(listOf<DrawStroke>()) }
    var current by remember { mutableStateOf<DrawStroke?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var color by remember { mutableStateOf(android.graphics.Color.BLACK) }
    var strokeWidth by remember { mutableFloatStateOf(7f) }
    var eraser by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun redraw() {
        bitmap.eraseColor(if (dark) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        (strokes + listOfNotNull(current)).forEach { stroke ->
            paint.color = stroke.color; paint.strokeWidth = stroke.width
            if (stroke.points.size == 1) {
                AndroidCanvas(bitmap).drawCircle(stroke.points[0].x, stroke.points[0].y, stroke.width / 2f, paint.apply { style = Paint.Style.FILL })
                paint.style = Paint.Style.STROKE
            } else {
                val path = Path().apply { moveTo(stroke.points.first().x, stroke.points.first().y); stroke.points.drop(1).forEach { lineTo(it.x, it.y) } }
                AndroidCanvas(bitmap).drawPath(path, paint)
            }
        }
        revision++
    }
    LaunchedEffect(strokes, current, dark) { redraw() }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Drawing", fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.W700) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                IconButton({ if (strokes.isNotEmpty()) { redo = redo + strokes.last(); strokes = strokes.dropLast(1) } }) { Icon(Icons.Outlined.Undo, "Undo") }
                IconButton({ if (redo.isNotEmpty()) { strokes = strokes + redo.last(); redo = redo.dropLast(1) } }) { Icon(Icons.Outlined.Redo, "Redo") }
                Box {
                    IconButton({ menuOpen = true }) { Icon(Icons.Outlined.MoreVert, "Drawing options") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text(if (dark) "Light background" else "Dark background") }, onClick = { dark = !dark; menuOpen = false })
                        DropdownMenuItem(
                            text = { Text("Clear drawing", color = TabutColors.DeleteRed) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = TabutColors.DeleteRed) },
                            onClick = { strokes = emptyList(); redo = emptyList(); current = null; menuOpen = false },
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Canvas(Modifier.weight(1f).fillMaxWidth().background(if (dark) Color.Black else Color.White).pointerInput(eraser, color, strokeWidth, dark) {
                detectDragGestures(
                    onDragStart = { point -> current = DrawStroke(listOf(Offset(point.x * widthPx / size.width, point.y * heightPx / size.height)), if (eraser) (if (dark) android.graphics.Color.BLACK else android.graphics.Color.WHITE) else color, strokeWidth * 2f) },
                    onDrag = { change, _ ->
                        change.consume()
                        // Use the finger's actual position (not accumulated
                        // deltas) so ink lands exactly under the finger.
                        val point = change.position
                        current = current?.let { it.copy(points = it.points + Offset(point.x * widthPx / size.width, point.y * heightPx / size.height)) }
                    },
                    onDragEnd = { current?.let { strokes = strokes + it }; current = null; redo = emptyList() },
                    onDragCancel = { current = null },
                )
            }) {
                @Suppress("UNUSED_EXPRESSION") revision
                // Stretch the bitmap over the whole canvas so what is
                // drawn lines up 1:1 with the touch mapping above.
                drawImage(
                    bitmap.asImageBitmap(),
                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ToolButton(Icons.Outlined.Create, "Pen", selected = !eraser) { eraser = false }
                        ToolButton(Icons.Outlined.AutoFixNormal, "Eraser", selected = eraser) { eraser = true }
                        Slider(
                            strokeWidth,
                            { strokeWidth = it },
                            valueRange = 2f..20f,
                            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                            colors = SliderDefaults.colors(thumbColor = TabutColors.Blue, activeTrackColor = TabutColors.Blue, inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                        )
                        IconButton(
                            onClick = {
                                if (strokes.isEmpty() && current == null) message = "Draw something first."
                                else ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().let(onSend)
                            },
                            modifier = Modifier.size(48.dp).clip(CircleShape).background(TabutColors.Blue),
                        ) { Icon(Icons.AutoMirrored.Rounded.Send, "Send drawing", tint = Color.White, modifier = Modifier.size(22.dp)) }
                    }
                    Row(
                        Modifier.padding(top = 12.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    ) {
                        listOf(
                            android.graphics.Color.BLACK,
                            android.graphics.Color.rgb(229, 57, 53),
                            android.graphics.Color.rgb(0, 121, 255),
                            android.graphics.Color.rgb(46, 204, 113),
                            android.graphics.Color.rgb(245, 145, 20),
                            android.graphics.Color.rgb(145, 60, 190),
                            android.graphics.Color.WHITE,
                        ).forEach { value ->
                            val selected = color == value && !eraser
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(Color(value))
                                    .border(
                                        if (selected) 1.5.dp else 0.5.dp,
                                        if (selected) TabutColors.Blue else MaterialTheme.colorScheme.outline,
                                        CircleShape,
                                    )
                                    .clickableScale(0.85f) { color = value; eraser = false },
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(message) { message?.let { com.example.app.ui.components.TabutToast.show(it); message = null } }
}

@Composable
private fun ToolButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp).clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
    ) {
        Icon(icon, label, Modifier.size(22.dp), tint = if (selected) TabutColors.Blue else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
