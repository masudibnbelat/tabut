package com.example.app.data.local

import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class DeviceDoc(val uri: Uri, val name: String, val size: Long, val modified: Long, val path: String = "")

data class GalleryPhoto(val uri: Uri, val name: String, val bucket: String = "")

data class GalleryVideo(val uri: Uri, val name: String, val durationMs: Long, val bucket: String = "")

/**
 * Pre-scanned device media. Once permission is granted, the
 * documents/photos/videos lists are scanned in the background
 * and kept ready (in memory and persisted), so opening
 * Documents, Photos or Videos shows files immediately instead
 * of a loading spinner. A quiet refresh runs when the cache
 * goes stale; the screens never block on it when a cached
 * list exists.
 */
object DeviceMediaCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _documents = MutableStateFlow<List<DeviceDoc>>(emptyList())
    val documents: StateFlow<List<DeviceDoc>> = _documents.asStateFlow()

    private val _photos = MutableStateFlow<List<GalleryPhoto>>(emptyList())
    val photos: StateFlow<List<GalleryPhoto>> = _photos.asStateFlow()

    private val _videos = MutableStateFlow<List<GalleryVideo>>(emptyList())
    val videos: StateFlow<List<GalleryVideo>> = _videos.asStateFlow()

    private val _scanningDocs = MutableStateFlow(false)
    val scanningDocs: StateFlow<Boolean> = _scanningDocs.asStateFlow()

    private val _scanningPhotos = MutableStateFlow(false)
    val scanningPhotos: StateFlow<Boolean> = _scanningPhotos.asStateFlow()

    private val _scanningVideos = MutableStateFlow(false)
    val scanningVideos: StateFlow<Boolean> = _scanningVideos.asStateFlow()

    @Volatile private var loaded = false
    @Volatile private var docsScannedAt = 0L
    @Volatile private var photosScannedAt = 0L
    @Volatile private var videosScannedAt = 0L

    private const val STALE_MS = 30 * 60 * 1000L

    fun canScanDocuments(context: Context): Boolean =
        (android.os.Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager()) ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED ||
            android.os.Build.VERSION.SDK_INT >= 33

    fun photosGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, mediaPermissionName(video = false)) == PackageManager.PERMISSION_GRANTED

    fun videosGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, mediaPermissionName(video = true)) == PackageManager.PERMISSION_GRANTED

    private fun mediaPermissionName(video: Boolean): String = when {
        android.os.Build.VERSION.SDK_INT >= 33 && video -> android.Manifest.permission.READ_MEDIA_VIDEO
        android.os.Build.VERSION.SDK_INT >= 33 -> android.Manifest.permission.READ_MEDIA_IMAGES
        else -> android.Manifest.permission.READ_EXTERNAL_STORAGE
    }

    /** Loads the persisted cache, then refreshes whatever is
     * stale or empty in the background. Safe to call often. */
    fun warmUp(context: Context, force: Boolean = false, forcePhotos: Boolean = false, forceVideos: Boolean = false) {
        val app = context.applicationContext
        if (!loaded) {
            loaded = true
            loadPersisted(app)
        }
        val now = System.currentTimeMillis()
        if (canScanDocuments(app) && !_scanningDocs.value && (force || _documents.value.isEmpty() || now - docsScannedAt > STALE_MS)) {
            _scanningDocs.value = true
            scope.launch {
                val docs = loadDeviceDocuments(app)
                _documents.value = docs
                docsScannedAt = System.currentTimeMillis()
                persistDocs(app, docs)
                _scanningDocs.value = false
            }
        }
        if (photosGranted(app) && !_scanningPhotos.value && (force || forcePhotos || _photos.value.isEmpty() || now - photosScannedAt > STALE_MS)) {
            _scanningPhotos.value = true
            scope.launch {
                val photos = loadGalleryPhotos(app)
                if (photos.isNotEmpty() || _photos.value.isEmpty()) {
                    _photos.value = photos
                    persistPhotos(app, photos)
                }
                photosScannedAt = System.currentTimeMillis()
                _scanningPhotos.value = false
            }
        }
        if (videosGranted(app) && !_scanningVideos.value && (force || forceVideos || _videos.value.isEmpty() || now - videosScannedAt > STALE_MS)) {
            _scanningVideos.value = true
            scope.launch {
                val videos = loadGalleryVideos(app)
                if (videos.isNotEmpty() || _videos.value.isEmpty()) {
                    _videos.value = videos
                    persistVideos(app, videos)
                }
                videosScannedAt = System.currentTimeMillis()
                _scanningVideos.value = false
            }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("tabut_media_cache", Context.MODE_PRIVATE)

    private fun loadPersisted(context: Context) {
        runCatching {
            val p = prefs(context)
            p.getString("docs", null)?.let { raw ->
                val array = JSONArray(raw)
                _documents.value = (0 until array.length()).map { i ->
                    val j = array.getJSONObject(i)
                    DeviceDoc(Uri.parse(j.optString("u")), j.optString("n"), j.optLong("s"), j.optLong("m"), j.optString("p"))
                }
            }
            p.getString("photos", null)?.let { raw ->
                val array = JSONArray(raw)
                _photos.value = (0 until array.length()).map { i ->
                    val j = array.getJSONObject(i)
                    GalleryPhoto(Uri.parse(j.optString("u")), j.optString("n"), j.optString("b"))
                }
            }
            p.getString("videos", null)?.let { raw ->
                val array = JSONArray(raw)
                _videos.value = (0 until array.length()).map { i ->
                    val j = array.getJSONObject(i)
                    GalleryVideo(Uri.parse(j.optString("u")), j.optString("n"), j.optLong("d"), j.optString("b"))
                }
            }
        }
    }

    private fun persistDocs(context: Context, docs: List<DeviceDoc>) {
        runCatching {
            val array = JSONArray()
            docs.forEach { d ->
                array.put(JSONObject().put("u", d.uri.toString()).put("n", d.name).put("s", d.size).put("m", d.modified).put("p", d.path))
            }
            prefs(context).edit().putString("docs", array.toString()).apply()
        }
    }

    private fun persistPhotos(context: Context, photos: List<GalleryPhoto>) {
        runCatching {
            val array = JSONArray()
            photos.forEach { p -> array.put(JSONObject().put("u", p.uri.toString()).put("n", p.name).put("b", p.bucket)) }
            prefs(context).edit().putString("photos", array.toString()).apply()
        }
    }

    private fun persistVideos(context: Context, videos: List<GalleryVideo>) {
        runCatching {
            val array = JSONArray()
            videos.forEach { v -> array.put(JSONObject().put("u", v.uri.toString()).put("n", v.name).put("d", v.durationMs).put("b", v.bucket)) }
            prefs(context).edit().putString("videos", array.toString()).apply()
        }
    }

    private suspend fun loadGalleryPhotos(context: Context): List<GalleryPhoto> = withContext(Dispatchers.IO) {
        val out = mutableListOf<GalleryPhoto>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, "bucket_display_name"),
                null,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val bucketCol = cursor.getColumnIndex("bucket_display_name")
                while (cursor.moveToNext() && out.size < 2000) {
                    out += GalleryPhoto(
                        ContentUris.withAppendedId(collection, cursor.getLong(idCol)),
                        cursor.getString(nameCol) ?: "photo.jpg",
                        if (bucketCol >= 0) cursor.getString(bucketCol).orEmpty() else "",
                    )
                }
            }
        }
        out
    }

    private suspend fun loadGalleryVideos(context: Context): List<GalleryVideo> = withContext(Dispatchers.IO) {
        val out = mutableListOf<GalleryVideo>()
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION, "bucket_display_name"),
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC, ${MediaStore.Video.Media._ID} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val bucketCol = cursor.getColumnIndex("bucket_display_name")
                while (cursor.moveToNext() && out.size < 2000) {
                    out += GalleryVideo(
                        ContentUris.withAppendedId(collection, cursor.getLong(idCol)),
                        cursor.getString(nameCol) ?: "video.mp4",
                        cursor.getLong(durCol),
                        if (bucketCol >= 0) cursor.getString(bucketCol).orEmpty() else "",
                    )
                }
            }
        }
        out
    }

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
     * Scans the phone for documents: MediaStore matched by MIME
     * type AND by file extension (many files carry a generic
     * MIME type), plus — with all-files access — a direct walk
     * of shared storage so unindexed files are found too.
     * Newest first.
     */
    suspend fun loadDeviceDocuments(context: Context): List<DeviceDoc> =
        withContext(Dispatchers.IO) {
            val byKey = LinkedHashMap<String, DeviceDoc>()
            fun add(doc: DeviceDoc) {
                val key = doc.path.ifBlank { "${doc.name.lowercase()}:${doc.size}" }
                if (key !in byKey) byKey[key] = doc
            }
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.MIME_TYPE,
                MediaStore.Files.FileColumns.DATA,
            )
            val mimePlaceholders = DOCUMENT_MIMES.joinToString(",") { "?" }
            val nameClauses = DOCUMENT_EXTENSIONS.joinToString(" OR ") {
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
            }
            val selection = "(${MediaStore.Files.FileColumns.MIME_TYPE} IN ($mimePlaceholders) OR $nameClauses)"
            val args = (DOCUMENT_MIMES + DOCUMENT_EXTENSIONS.map { "%.$it" }).toTypedArray()
            // With all-files access (or before Android 11) a
            // direct file check is reliable, so MediaStore
            // rows whose file was moved or deleted can be
            // dropped here instead of failing with ENOENT
            // when tapped. Without that access the content
            // URI may still read fine, so rows are kept.
            val canWalk = android.os.Build.VERSION.SDK_INT < 30 ||
                android.os.Environment.isExternalStorageManager()
            runCatching {
                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    args,
                    "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                    val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: continue
                        val size = cursor.getLong(sizeCol)
                        if (size <= 0L) continue
                        val path = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                        if (canWalk && path.isNotBlank() && !File(path).exists()) continue
                        add(
                            DeviceDoc(
                                uri = ContentUris.withAppendedId(collection, id),
                                name = name,
                                size = size,
                                modified = cursor.getLong(dateCol) * 1000L,
                                path = path,
                            ),
                        )
                    }
                }
            }
            // Direct storage walk: catches files MediaStore never
            // indexed. Needs all-files access on Android 11+.
            if (canWalk) {
                runCatching {
                    val root = android.os.Environment.getExternalStorageDirectory()
                    val skipDirs = setOf("data", "obb", ".thumbnails", "cache")
                    fun walk(dir: File, depth: Int) {
                        if (depth > 4) return
                        val children = dir.listFiles() ?: return
                        for (child in children) {
                            if (child.isDirectory) {
                                val name = child.name
                                if (name.startsWith(".") || name.lowercase() in skipDirs) continue
                                if (name == "Android") continue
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
}
