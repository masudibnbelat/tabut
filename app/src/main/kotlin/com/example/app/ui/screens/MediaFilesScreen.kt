package com.example.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.example.app.ui.components.EmptyIllustration
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.FilterPill
import com.example.app.ui.components.SearchPill
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.TabutColors
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.app.data.model.ChatMessage
import com.example.app.data.model.MessageKind
import com.example.app.data.repository.ChatRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val linkRegex = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaFilesScreen(repository: ChatRepository, chatId: String?, initialTab: Int, onBrowse: (() -> Unit)? = null, onPick: ((Uri, String) -> Unit)? = null, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var messages by remember(chatId) { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var tab by remember { mutableIntStateOf(initialTab) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val tabs = if (chatId == null) listOf("All", "PDF", "Word", "Sheets", "Slides") else listOf("Photos", "Videos", "Documents", "Links")
    LaunchedEffect(chatId) {
        messages = if (chatId == null) repository.allMessages() else repository.messages(chatId).first()
        loading = false
    }
    val docs = messages.filter { it.kind == MessageKind.DOCUMENT && it.deletedBy.isNullOrBlank() }.sortedByDescending { it.timestamp }

    // Document-picker mode (chatId == null) scans the phone's own
    // documents (PDF, Office files, text, archives…), not chat
    // history. MediaStore alone misses files it never indexed or
    // stored with a generic MIME type, so with all-files access
    // the scan also walks shared storage directly.
    var deviceDocs by remember { mutableStateOf<List<DeviceDoc>>(emptyList()) }
    var docsLoading by remember { mutableStateOf(chatId == null) }
    var scanNonce by remember { mutableIntStateOf(0) }
    var storageGranted by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    var allFilesAccess by remember {
        mutableStateOf(
            android.os.Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager(),
        )
    }
    val storageLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        storageGranted = granted
    }
    // Returning from the system settings page refreshes the
    // all-files answer and rescans.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val now = android.os.Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager()
                if (now != allFilesAccess) {
                    allFilesAccess = now
                    scanNonce++
                }
                storageGranted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val canScan = allFilesAccess || storageGranted || android.os.Build.VERSION.SDK_INT >= 33
    LaunchedEffect(chatId, storageGranted, allFilesAccess, scanNonce) {
        if (chatId == null) {
            docsLoading = true
            deviceDocs = if (canScan) loadDeviceDocuments(context) else emptyList()
            docsLoading = false
        }
    }
    val shownDeviceDocs = deviceDocs.filter { doc ->
        val name = doc.name.lowercase()
        val matchesSearch = query.isBlank() || name.contains(query.trim().lowercase())
        when (tab) {
            1 -> name.endsWith(".pdf")
            2 -> name.endsWith(".doc") || name.endsWith(".docx")
            3 -> name.endsWith(".xls") || name.endsWith(".xlsx") || name.endsWith(".csv")
            4 -> name.endsWith(".ppt") || name.endsWith(".pptx")
            else -> true
        } && matchesSearch
    }
    val shown = if (chatId == null) {
        docs.filter { doc ->
            val name = doc.fileName.orEmpty().lowercase()
            val matchesSearch = query.isBlank() || name.contains(query.trim().lowercase())
            when (tab) {
                1 -> name.endsWith(".pdf")
                2 -> name.endsWith(".doc") || name.endsWith(".docx")
                3 -> name.endsWith(".xls") || name.endsWith(".xlsx") || name.endsWith(".csv")
                4 -> name.endsWith(".ppt") || name.endsWith(".pptx")
                else -> true
            } && matchesSearch
        }
    } else when (tab) {
        0 -> messages.filter { it.kind == MessageKind.IMAGE || it.kind == MessageKind.DRAWING }
        1 -> messages.filter { it.kind == MessageKind.VIDEO }
        2 -> docs
        else -> messages.filter { linkRegex.containsMatchIn(it.text) }
    }

    fun open(fileMessage: ChatMessage) {
        scope.launch {
            var item = fileMessage
            if (item.mediaPath == null && item.mediaId != null) {
                repository.ensureMedia(item)
                item = repository.messages(item.chatId).first().firstOrNull { it.id == item.id } ?: item
            }
            val path = item.mediaPath
            if (path == null || !File(path).exists()) { message = "This file is not available on this phone."; return@launch }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
            val mime = when (item.kind) {
                MessageKind.IMAGE, MessageKind.DRAWING -> "image/*"
                MessageKind.VIDEO -> "video/*"
                MessageKind.VOICE -> "audio/*"
                else -> context.contentResolver.getType(uri) ?: "*/*"
            }
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }) }.onFailure { message = "No app is installed to open this file." }
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (chatId == null) "Documents" else "Media and Files", fontSize = 20.sp, fontWeight = FontWeight.W700) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (chatId != null) MediaTabs(tabs, tab) { tab = it }
            if (chatId == null) {
                SearchPill(query, { query = it }, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), placeholder = "Search documents")
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tabs.forEachIndexed { index, label -> FilterPill(label, tab == index) { tab = index } }
                }
                if (onBrowse != null) Button(
                    onClick = onBrowse,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(48.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                ) { Icon(Icons.Outlined.FolderOpen, null, Modifier.size(19.dp)); Text(" Browse files…", fontWeight = FontWeight.W700) }
                // Scan card: rescan the phone, and (on Android 11+)
                // offer all-files access so the scan can see every
                // document, not only the ones MediaStore indexed.
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Documents on this phone", fontWeight = FontWeight.W700, fontSize = 16.sp)
                                Text(
                                    when {
                                        docsLoading -> "Scanning…"
                                        deviceDocs.isEmpty() -> "No documents found yet"
                                        deviceDocs.size == 1 -> "1 document found"
                                        else -> "${deviceDocs.size} documents found"
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            if (docsLoading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            else IconButton(onClick = { scanNonce++ }) {
                                Icon(Icons.Outlined.Refresh, "Rescan documents", tint = TabutColors.Blue)
                            }
                        }
                        if (!allFilesAccess && android.os.Build.VERSION.SDK_INT >= 30) {
                            Text(
                                "Allow all-files access so the scan can find every PDF and Office file on the phone.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            PillButton("Allow all-files access", {
                                val intent = Intent(
                                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                                runCatching { context.startActivity(intent) }.onFailure {
                                    runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                                }
                            }, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            if (chatId == null) {
                when {
                    !canScan -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 36.dp)) {
                            EmptyIllustration(
                                icon = Icons.Outlined.Description,
                                title = "Allow storage access",
                                subtitle = "Tabut needs storage access to scan your documents. You can also use Browse files… above.",
                            )
                            PillButton("Allow access", { storageLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE) }, Modifier.fillMaxWidth(0.7f))
                        }
                    }
                    docsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    shownDeviceDocs.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyIllustration(
                            icon = Icons.Outlined.Description,
                            title = "No documents found",
                            subtitle = "Tap the rescan button above, allow all-files access for a full scan, or use Browse files… to pick from storage.",
                        )
                    }
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(shownDeviceDocs, key = { it.uri.toString() }) { doc ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick?.invoke(doc.uri, doc.name) }.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val lower = doc.name.lowercase()
                                val icon = when {
                                    lower.endsWith(".pdf") -> Icons.Outlined.PictureAsPdf
                                    lower.endsWith(".doc") || lower.endsWith(".docx") -> Icons.Outlined.Description
                                    lower.endsWith(".xls") || lower.endsWith(".xlsx") || lower.endsWith(".csv") -> Icons.Outlined.TableChart
                                    lower.endsWith(".ppt") || lower.endsWith(".pptx") -> Icons.Outlined.Slideshow
                                    else -> Icons.Outlined.InsertDriveFile
                                }
                                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                    Icon(icon, null, Modifier.size(22.dp), tint = if (icon == Icons.Outlined.PictureAsPdf) TabutColors.DeleteRed else TabutColors.Blue)
                                }
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text(doc.name, fontWeight = FontWeight.W600, maxLines = 2)
                                    val sizeLabel = when { doc.size >= 1024 * 1024 -> "%.1f MB".format(doc.size / 1024.0 / 1024.0); doc.size >= 1024 -> "%.1f KB".format(doc.size / 1024.0); doc.size > 0 -> "${doc.size} B"; else -> "File" }
                                    val folder = doc.path.substringBeforeLast('/', "").substringAfterLast('/', "")
                                    Text(
                                        "$sizeLabel • ${SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(doc.modified))}" + if (folder.isNotBlank()) " • $folder" else "",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                    )
                                }
                                Icon(Icons.AutoMirrored.Outlined.Send, null, tint = TabutColors.Blue)
                            }
                            HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            } else if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else if (shown.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyIllustration(
                    icon = when { tab == 0 -> Icons.Outlined.Image; tab == 1 -> Icons.Outlined.PlayCircle; tab == 3 -> Icons.Outlined.Link; else -> Icons.Outlined.Description },
                    title = when (tab) { 0 -> "No photos shared yet"; 1 -> "No videos shared yet"; 2 -> "No documents shared yet"; else -> "No links shared yet" },
                    subtitle = "Files shared in this chat will appear here.",
                )
            } else if (chatId != null && (tab == 0 || tab == 1)) LazyVerticalGrid(
                GridCells.Fixed(3),
                contentPadding = PaddingValues(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                gridItems(shown, key = { it.id }) { item ->
                    Box(
                        Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickableScale(0.96f) { open(item) },
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(item.mediaPath, "Shared media", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        if (tab == 1) Icon(Icons.Outlined.PlayCircle, null, Modifier.size(30.dp), tint = Color.White)
                    }
                }
            } else LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.id }) { item ->
                    if (chatId != null && tab == 0) {
                        AsyncImage(item.mediaPath, "Shared photo", Modifier.fillMaxWidth().padding(8.dp).height(210.dp).clickableScale(0.96f) { open(item) }, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    } else Row(Modifier.fillMaxWidth().clickable {
                        if (chatId != null && tab == 3) {
                            val url = linkRegex.find(item.text)?.value ?: return@clickable
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        } else open(item)
                    }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        val icon = when {
                            chatId != null && tab == 3 -> Icons.Outlined.Link
                            item.fileName.orEmpty().lowercase().endsWith(".pdf") -> Icons.Outlined.PictureAsPdf
                            item.fileName.orEmpty().lowercase().let { it.endsWith(".doc") || it.endsWith(".docx") } -> Icons.Outlined.Description
                            else -> Icons.Outlined.InsertDriveFile
                        }
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(22.dp), tint = if (icon == Icons.Outlined.PictureAsPdf) TabutColors.DeleteRed else TabutColors.Blue)
                        }
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(item.fileName ?: item.preview, fontWeight = FontWeight.W600, maxLines = 2)
                            val file = item.mediaPath?.let(::File)
                            val size = file?.takeIf { it.exists() }?.length() ?: 0L
                            val sizeLabel = when { size >= 1024 * 1024 -> "%.1f MB".format(size / 1024.0 / 1024.0); size >= 1024 -> "%.1f KB".format(size / 1024.0); size > 0 -> "$size B"; else -> "File" }
                            Text("$sizeLabel • ${SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(item.timestamp))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Outlined.Download, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }
    LaunchedEffect(message) { message?.let { com.example.app.ui.components.TabutToast.show(it); message = null } }
}

@Composable
private fun MediaTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            tabs.forEachIndexed { index, label ->
                Column(
                    Modifier.weight(1f).clickable { onSelect(index) }.padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.W600,
                        color = if (selected == index) TabutColors.Blue else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.width(52.dp).height(3.dp).clip(RoundedCornerShape(2.dp))
                            .background(if (selected == index) TabutColors.Blue else Color.Transparent),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
    }
}


private data class DeviceDoc(val uri: Uri, val name: String, val size: Long, val modified: Long, val path: String = "")

private val DOCUMENT_EXTENSIONS = listOf(
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
    "txt", "csv", "rtf", "epub", "odt", "ods", "odp",
    "zip", "rar", "7z", "md",
)

private val DOCUMENT_MIMES = listOf(
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain",
    "text/csv",
    "application/zip",
    "application/rtf",
    "application/epub+zip",
    "application/vnd.oasis.opendocument.text",
    "application/vnd.oasis.opendocument.spreadsheet",
    "application/vnd.oasis.opendocument.presentation",
)

/**
 * Scans the phone for documents: MediaStore matched by MIME type
 * AND by file extension (many files carry a generic MIME type),
 * plus — with all-files access — a direct walk of shared storage
 * so unindexed files are found too. Newest first.
 */
private suspend fun loadDeviceDocuments(context: android.content.Context): List<DeviceDoc> =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val byKey = LinkedHashMap<String, DeviceDoc>()
        fun add(doc: DeviceDoc) {
            val key = doc.path.ifBlank { "${doc.name.lowercase()}:${doc.size}" }
            if (key !in byKey) byKey[key] = doc
        }
        val collection = android.provider.MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            android.provider.MediaStore.Files.FileColumns._ID,
            android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME,
            android.provider.MediaStore.Files.FileColumns.SIZE,
            android.provider.MediaStore.Files.FileColumns.DATE_MODIFIED,
            android.provider.MediaStore.Files.FileColumns.MIME_TYPE,
            android.provider.MediaStore.Files.FileColumns.DATA,
        )
        val mimePlaceholders = DOCUMENT_MIMES.joinToString(",") { "?" }
        val nameClauses = DOCUMENT_EXTENSIONS.joinToString(" OR ") {
            "${android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
        }
        val selection = "(${android.provider.MediaStore.Files.FileColumns.MIME_TYPE} IN ($mimePlaceholders) OR $nameClauses)"
        val args = (DOCUMENT_MIMES + DOCUMENT_EXTENSIONS.map { "%.$it" }).toTypedArray()
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                args,
                "${android.provider.MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Files.FileColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Files.FileColumns.DATE_MODIFIED)
                val dataCol = cursor.getColumnIndex(android.provider.MediaStore.Files.FileColumns.DATA)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    add(
                        DeviceDoc(
                            uri = android.content.ContentUris.withAppendedId(collection, id),
                            name = name,
                            size = cursor.getLong(sizeCol),
                            modified = cursor.getLong(dateCol) * 1000L,
                            path = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else "",
                        ),
                    )
                }
            }
        }
        // Direct storage walk: catches files MediaStore never
        // indexed. Needs all-files access on Android 11+.
        val canWalk = android.os.Build.VERSION.SDK_INT < 30 ||
            android.os.Environment.isExternalStorageManager()
        if (canWalk) {
            runCatching {
                val root = android.os.Environment.getExternalStorageDirectory()
                val skipDirs = setOf("data", "obb", ".thumbnails", "cache")
                fun walk(dir: File, depth: Int) {
                    if (depth > 7) return
                    val children = dir.listFiles() ?: return
                    for (child in children) {
                        if (child.isDirectory) {
                            val name = child.name
                            if (name.startsWith(".") || name.lowercase() in skipDirs) continue
                            if (dir.name == "Android" && (name == "data" || name == "obb")) continue
                            walk(child, depth + 1)
                        } else if (child.isFile) {
                            val ext = child.extension.lowercase()
                            if (ext in DOCUMENT_EXTENSIONS && child.length() > 0L) {
                                add(
                                    DeviceDoc(
                                        uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", child),
                                        name = child.name,
                                        size = child.length(),
                                        modified = child.lastModified(),
                                        path = child.absolutePath,
                                    ),
                                )
                            }
                        }
                    }
                }
                if (root != null && root.exists()) walk(root, 0)
            }
        }
        byKey.values.sortedByDescending { it.modified }
    }
