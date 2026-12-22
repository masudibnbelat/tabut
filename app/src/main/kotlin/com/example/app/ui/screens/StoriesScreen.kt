package com.example.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.model.Contact
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.EmptyIllustration
import com.example.app.ui.components.SettingRowCard
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.AppColors
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.scaled
import kotlinx.coroutines.Dispatchers
<<<<<<< HEAD
import kotlinx.coroutines.delay
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.app.ui.components.AlbumIcon

<<<<<<< HEAD
/** JSONObject.optString turns a JSON null into the literal
 * text "null" — a display name the user never set arrived
 * as exactly that and rendered under the story tile.
 * Anything blank or "null" counts as missing. This also
 * heals the cached feed, which stored authorName "null". */
private fun String?.cleanNull(): String =
    this?.takeIf { it.isNotBlank() && it != "null" } ?: ""

=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
private data class Story(
    val id: String, val author: String, val authorName: String, val hasAvatar: Boolean,
    val kind: String, val text: String, val mediaUrl: String, val createdAt: Long,
    val expiresAt: Long, val visibility: String, val viewCount: Int, val viewed: Boolean,
    /** End-to-end encryption envelope; empty for old stories. */
    val keyEnvelope: String = "",
) {
    fun toJson() = JSONObject().put("id", id).put("author_username", author).put("author_display_name", authorName)
        .put("author_has_avatar", hasAvatar).put("kind", kind).put("text", text).put("media_url", mediaUrl)
        .put("created_at", createdAt / 1000).put("expires_at", expiresAt / 1000).put("visibility", visibility)
        .put("view_count", viewCount).put("viewed_by_me", viewed).put("key_envelope", keyEnvelope)
    companion object {
<<<<<<< HEAD
        fun from(j: JSONObject): Story {
            val author = j.optString("author_username").cleanNull()
            return Story(j.optString("id").cleanNull(), author,
                j.optString("author_display_name").cleanNull().ifBlank { author },
                j.optBoolean("author_has_avatar"),
                j.optString("kind").cleanNull().ifBlank { "text" },
                j.optString("text").cleanNull(), j.optString("media_url").cleanNull(),
                j.optLong("created_at") * 1000, j.optLong("expires_at") * 1000,
                j.optString("visibility").cleanNull().ifBlank { "friends" },
                j.optInt("view_count"), j.optBoolean("viewed_by_me"),
            // A JSON null envelope reads back as the text "null";
            // only a real e2eeg1 envelope counts.
                j.optString("key_envelope").takeIf { it.startsWith("e2eeg1.") } ?: "")
        }
=======
        fun from(j: JSONObject) = Story(j.optString("id"), j.optString("author_username"), j.optString("author_display_name").ifBlank { j.optString("author_username") },
            j.optBoolean("author_has_avatar"), j.optString("kind", "text"), j.optString("text"), j.optString("media_url"),
            j.optLong("created_at") * 1000, j.optLong("expires_at") * 1000, j.optString("visibility", "friends"), j.optInt("view_count"), j.optBoolean("viewed_by_me"),
            // A JSON null envelope reads back as the text "null";
            // only a real e2eeg1 envelope counts.
            j.optString("key_envelope").takeIf { it.startsWith("e2eeg1.") } ?: "")
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    }
}

private fun audienceLabel(visibility: String) = if (visibility == "specific") "Specific contacts" else "Friends"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoriesScreen(session: Session, api: ApiClient, repository: ChatRepository, onOpenChat: (Contact) -> Unit, gridState: LazyGridState, scrollToTopSignal: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The Story tab was tapped: smoothly scroll back to
    // the very top of the grid. Already at the top does nothing.
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0 &&
            (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0)
        ) {
            gridState.animateScrollToItem(0)
        }
    }
    // Start from the saved feed so the Story tab shows
    // instantly on every visit — no loading spinner, even
    // when there are no stories. The network refresh runs
    // quietly behind it (v3.16.3).
    val storyPrefs = remember { context.getSharedPreferences("tabut_stories", 0) }
    var stories by remember {
        mutableStateOf(
            runCatching {
                val cached = JSONArray(storyPrefs.getString("feed_cache", "[]"))
                (0 until cached.length()).map { Story.from(cached.getJSONObject(it)) }
                    .filter { it.id.isNotBlank() && it.expiresAt > System.currentTimeMillis() }
            }.getOrDefault(emptyList()),
        )
    }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var createOpen by remember { mutableStateOf(false) }
    var textEditorOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<List<Story>?>(null) }
    var viewIndex by remember { mutableIntStateOf(0) }
    val prefs = remember { context.getSharedPreferences("tabut_stories", 0) }
    val audiencePrefs = remember { context.getSharedPreferences("tabut_story_audience", 0) }
    val contacts by repository.contacts().collectAsState(initial = emptyList())
    val friends = contacts.filter { it.kind == "chat" && !it.hidden && it.username.isNotBlank() && !it.username.equals(session.username, true) }
    val ownStories = stories.filter { it.author.equals(session.username, true) }
    // A hidden (Black Hole) chat's owner is hidden everywhere
    // normal: no Buddies row (friends already excludes them) and
    // no stories in the grid either.
    val hiddenAuthors = contacts.filter { it.hidden }.map { it.username.lowercase() }.toSet()
    val otherStories = stories.filterNot {
        it.author.equals(session.username, true) || it.author.lowercase() in hiddenAuthors
    }

    fun visibilityFor(kind: String) = audiencePrefs.getString("vis_$kind", "friends") ?: "friends"
    fun specificFor(kind: String) = audiencePrefs.getStringSet("spec_$kind", emptySet()) ?: emptySet()

    // Story media downloads itself as soon as the feed
    // lands — every photo and video is fetched and decrypted
    // into permanent storage in the background, so opening
    // a story never waits on the network, not even the
    // first time. Files for stories that left the feed
    // (expired or deleted) are pruned in the same pass.
    fun prefetchStories(list: List<Story>) {
        scope.launch(Dispatchers.IO) {
            list.forEach { story ->
                if (story.kind == "photo" || story.kind == "video") {
                    ensureStoryMedia(context, story, api, session.token, repository)
                }
            }
            val liveIds = list.map { it.id }.toSet()
            storyDir(context).listFiles()?.forEach { file ->
                val id = file.name.removePrefix("story_").substringBefore('.').removeSuffix("_thumb")
                if (id !in liveIds) file.delete()
            }
        }
    }

    suspend fun load() {
        // Background refresh: the saved feed is already on
        // screen, so no spinner ever shows for this.
        error = null
        runCatching { api.storyFeed(session.token) }.onSuccess { array ->
            stories = (0 until array.length()).map { Story.from(array.getJSONObject(it)) }
                .filter { it.id.isNotBlank() && it.expiresAt > System.currentTimeMillis() }
            prefs.edit().putString("feed_cache", JSONArray(stories.map { it.toJson() }).toString()).apply()
            prefetchStories(stories)
        }.onFailure {
            // Keep showing the saved feed; only surface the
            // error when there is nothing saved to show.
            if (stories.isEmpty()) error = it.message
        }
    }
    LaunchedEffect(Unit) { load() }

    // Stories are end-to-end encrypted: the text and the media
    // key are wrapped for every viewer (and for me) and the
    // media bytes are uploaded as ciphertext. A viewer whose
    // key is not ready yet is left out of this one story (and
    // named in a toast) instead of blocking the whole post;
    // nobody ever receives a readable copy.
    suspend fun postEncrypted(kind: String, text: String, mediaId: String?, mediaMaterial: String?) {
        val visibility = visibilityFor(kind)
        val visibleTo = if (visibility == "specific") specificFor(kind).toList() else friends.map { it.username }
        val sealed = repository.encryptStoryEnvelope(visibleTo, text, mediaMaterial)
        val envelope = sealed.envelope
        if (envelope == null) {
            error = if (sealed.skipped.isNotEmpty()) {
                val names = sealed.skipped.joinToString(", ") { "@$it" }
                "Could not encrypt for $names — ask them to open Tabut once, then try again. Story not posted."
            } else {
                "This story could not be encrypted, so it was not posted."
            }
            return
        }
        runCatching { api.createStory(session.token, kind, "", visibility, sealed.included, mediaId, envelope) }
            .onSuccess {
                if (sealed.skipped.isNotEmpty()) {
                    val names = sealed.skipped.joinToString(", ") { "@$it" }
                    com.example.app.ui.components.TabutToast.show(
                        "Story posted, but $names could not receive it yet — ask them to open Tabut once for future stories.",
                    )
                }
                load()
            }
            .onFailure { error = it.message }
    }

    fun post(kind: String, text: String, mediaId: String?) {
        scope.launch { postEncrypted(kind, text, mediaId, null) }
    }

    var mediaBusy by remember { mutableStateOf(false) }
    var photoManagerOpen by remember { mutableStateOf(false) }
    var videoManagerOpen by remember { mutableStateOf(false) }
    var editorUri by remember { mutableStateOf<android.net.Uri?>(null) }

    fun uploadAndPost(kind: String, bytes: ByteArray) {
        scope.launch {
            mediaBusy = true
            runCatching {
                // Convert first (photo -> WebP, video -> MP4),
                // then encrypt, then upload ciphertext.
                val converted = if (kind == "photo") {
                    com.example.app.data.media.MediaConverter.imageToWebP(bytes)
                } else {
                    com.example.app.data.media.MediaConverter.videoToMp4(context, bytes)
                        ?: if (com.example.app.data.media.MediaConverter.isMp4(bytes)) bytes
                        else error("This video could not be converted to MP4.")
                }
                val material = repository.newStoryMaterial()
                val mediaId = api.uploadMedia(session.token, if (kind == "photo") "image" else "video", repository.encryptStoryMedia(converted, material))
                mediaId to material
            }.onSuccess { (mediaId, material) -> postEncrypted(kind, "", mediaId, material) }
                .onFailure { error = it.message }
            mediaBusy = false
        }
    }

    fun uploadVideoAndPost(uri: android.net.Uri) {
        scope.launch {
            mediaBusy = true
            runCatching {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read media") }
                val converted = com.example.app.data.media.MediaConverter.videoToMp4(context, bytes)
                    ?: if (com.example.app.data.media.MediaConverter.isMp4(bytes)) bytes
                    else error("This video could not be converted to MP4.")
                val material = repository.newStoryMaterial()
                val mediaId = api.uploadMedia(session.token, "video", repository.encryptStoryMedia(converted, material))
                mediaId to material
            }.onSuccess { (mediaId, material) -> postEncrypted("video", "", mediaId, material) }
                .onFailure { error = it.message }
            mediaBusy = false
        }
    }

    // Back closes the story viewer, then the manager/editor,
    // and only then leaves the tab.
    androidx.activity.compose.BackHandler(enabled = viewing != null || photoManagerOpen || videoManagerOpen || editorUri != null) {
        when {
            viewing != null -> { viewing = null; scope.launch { load() } }
            editorUri != null -> editorUri = null
            photoManagerOpen -> photoManagerOpen = false
            videoManagerOpen -> videoManagerOpen = false
        }
    }

    // Home already applied the status-bar inset before this screen
    // is shown, so this Scaffold must not add it a second time —
    // doing so left a tall blank strip above the "Story" title.
    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Story", fontSize = 24.sp, fontWeight = FontWeight.W800, modifier = Modifier.weight(1f))
                // Three-dot opens the settings sheet directly — no
                // intermediate dropdown menu.
                IconButton({ settingsOpen = true }) { Icon(Icons.Outlined.MoreVert, "Story settings", Modifier.size(24.dp)) }
            }
            if (mediaBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = TabutColors.Blue)
            // Buddies live in the Buddies tab now; Story is just
            // stories, with bigger tiles (2 columns).
            Box(Modifier.fillMaxSize()) {
                when {
                    loading && stories.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    stories.isEmpty() -> EmptyIllustration(
                        icon = AlbumIcon,
                        title = "No stories yet",
                        subtitle = "Tap Add to story to post the first one.",
                        buttonText = "+  Add to story",
                        onButton = { createOpen = true },
                        modifier = Modifier.align(Alignment.Center),
                    )
                    else -> LazyVerticalGrid(
                        GridCells.Fixed(2),
                        state = gridState,
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item { AddStoryTile(session, repository) { createOpen = true } }
                        items(ownStories, key = { "own-${it.id}" }) { story ->
                            Box(Modifier.animateItem()) { StoryTile(story, api, session.token, context, repository, true) { viewing = ownStories; viewIndex = ownStories.indexOf(story) } }
                        }
                        items(otherStories, key = { it.id }) { story ->
                            Box(Modifier.animateItem()) { StoryTile(story, api, session.token, context, repository, false) { viewing = otherStories; viewIndex = otherStories.indexOf(story) } }
                        }
                    }
                }
                error?.let { msg ->
                    Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                        Text(msg, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
        }
    }

    if (createOpen) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { createOpen = false }, padded = false) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text("Add to story", fontSize = 20.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(horizontal = 20.dp))
                Text("Choose what to post.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                Spacer(Modifier.height(8.dp))
                SettingRowCard(Icons.Outlined.TextFields, "Text story", "Who can see it: ${audienceLabel(visibilityFor("text"))}") {
                    createOpen = false
                    textEditorOpen = true
                }
                SettingRowCard(Icons.Outlined.Image, "Photo story", "Who can see it: ${audienceLabel(visibilityFor("photo"))}") {
                    createOpen = false
                    photoManagerOpen = true
                }
                SettingRowCard(Icons.Outlined.PlayCircle, "Video story", "Who can see it: ${audienceLabel(visibilityFor("video"))}") {
                    createOpen = false
                    videoManagerOpen = true
                }
            }
        }
    }

    if (textEditorOpen) {
        TextStorySheet(
            onDismiss = { textEditorOpen = false },
            onPost = { text -> textEditorOpen = false; post("text", text, null) },
        )
    }

    if (settingsOpen) {
        StorySettingsSheet(friends, audiencePrefs, onDismiss = { settingsOpen = false })
    }

    viewing?.let { list ->
        if (list.isNotEmpty()) StoryViewer(list, viewIndex, session, api, context, repository, onIndex = { viewIndex = it }, onClose = { viewing = null; scope.launch { load() } })
    }

    // Photo/Video manager, same as in chat: gallery grid, then
    // the editor (crop/markup/rotate) or video preview, then post.
    if (photoManagerOpen) {
        PhotoManagerScreen(
            onBack = { photoManagerOpen = false },
            onPick = { uri ->
                photoManagerOpen = false
                // Animated images post as-is (the editor
                // would flatten them); ordinary photos go
                // through crop/markup first.
                val mime = context.contentResolver.getType(uri).orEmpty()
                if (mime == "image/gif" || mime == "image/webp") {
                    scope.launch {
                        val bytes = withContext(Dispatchers.IO) {
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        }
                        if (bytes != null && com.example.app.data.media.MediaConverter.isAnimatedImage(bytes)) {
                            uploadAndPost("photo", bytes)
                        } else {
                            editorUri = uri
                        }
                    }
                } else {
                    editorUri = uri
                }
            },
        )
    }
    if (videoManagerOpen) {
        VideoManagerScreen(
            onBack = { videoManagerOpen = false },
            onSend = { uri -> videoManagerOpen = false; uploadVideoAndPost(uri) },
        )
    }
    editorUri?.let { uri ->
        PhotoEditorScreen(
            uri = uri,
            onBack = { editorUri = null },
            onSend = { bytes, _ -> editorUri = null; uploadAndPost("photo", bytes) },
            confirmLabel = "Post story",
        )
    }
}

@Composable private fun AddStoryTile(session: Session, repository: ChatRepository, onClick: () -> Unit) {
    // My own profile picture sits behind the + as a soft
    // watermark — the tile reads as "your story" at a
    // glance. No picture yet: the plain card stays.
    var ownPhoto by remember(session.username) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(session.username) {
        ownPhoto = repository.loadAvatarBitmap(session.username, 512)
    }
    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.78f).clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            ownPhoto?.let { photo ->
                Image(
                    photo.asImageBitmap(),
                    null,
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alpha = 0.45f,
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.38f)),
                        ),
                    ),
                )
            }
            Box(Modifier.size(44.dp).clip(CircleShape).background(TabutColors.Blue), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Add, null, Modifier.size(24.dp), tint = Color.White)
            }
        }
        Text("Add to story", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, fontWeight = FontWeight.W600, modifier = Modifier.padding(top = 5.dp))
    }
}

/** Decrypted story text (falls back to the stored text for
 * pre-encryption stories). */
@Composable
private fun rememberStoryText(story: Story, repository: ChatRepository): String {
<<<<<<< HEAD
    var text by remember(story.id) { mutableStateOf(story.text.cleanNull()) }
    LaunchedEffect(story.id, story.keyEnvelope) {
        if (story.keyEnvelope.isNotBlank()) {
            repository.decryptStoryEnvelope(story.author, story.keyEnvelope)?.let { text = it.text.cleanNull() }
=======
    var text by remember(story.id) { mutableStateOf(story.text) }
    LaunchedEffect(story.id, story.keyEnvelope) {
        if (story.keyEnvelope.isNotBlank()) {
            repository.decryptStoryEnvelope(story.author, story.keyEnvelope)?.let { text = it.text }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        }
    }
    return text
}

/** Downloads a story's media and decrypts it when the story
 * carries an envelope. Returns the plain bytes, or null. */
private suspend fun loadStoryMediaBytes(story: Story, api: ApiClient, token: String, repository: ChatRepository): ByteArray? {
    val bytes = runCatching { api.authenticatedBytes(token, story.mediaUrl) }.getOrNull() ?: return null
    if (story.keyEnvelope.isBlank()) return bytes
    val material = repository.decryptStoryEnvelope(story.author, story.keyEnvelope)?.mediaKey ?: return null
    return repository.decryptStoryMedia(bytes, material)
}

/** Permanent home for downloaded story media. The cache
 * folder can be purged by the system, which made stories
 * load all over again; filesDir survives until the story
 * itself expires and the prune pass removes it. */
private fun storyDir(context: android.content.Context): File =
    File(context.filesDir, "stories").apply { mkdirs() }

private fun storyMediaFile(context: android.content.Context, story: Story): File =
    File(storyDir(context), if (story.kind == "video") "story_${story.id}.mp4" else "story_${story.id}.img")

/**
 * The story's decrypted media file, downloading it first
 * when needed. Once a story has loaded once its file stays
 * on the phone, so every later open is instant. Writes go
 * through a temp file so a half-finished download is never
 * read as the story.
 */
private suspend fun ensureStoryMedia(
    context: android.content.Context,
    story: Story,
    api: ApiClient,
    token: String,
    repository: ChatRepository,
): File? {
    val file = storyMediaFile(context, story)
    if (file.exists() && file.length() > 0) return file
    // Older builds kept story media in the cache folder;
    // move a surviving copy instead of downloading again.
    val legacy = File(context.cacheDir, file.name)
    if (legacy.exists() && legacy.length() > 0) {
        val moved = runCatching { legacy.copyTo(file, overwrite = true); legacy.delete() }.isSuccess
        if (moved) return file
    }
    val bytes = loadStoryMediaBytes(story, api, token, repository) ?: return null
    val tmp = File(storyDir(context), "story_${story.id}.tmp")
    val written = runCatching {
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }.isSuccess
    return if (written && file.exists()) file else null
}

@Composable private fun StoryTile(story: Story, api: ApiClient, token: String, context: android.content.Context, repository: ChatRepository, mine: Boolean, onClick: () -> Unit) {
    var image by remember(story.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    val storyText = rememberStoryText(story, repository)
    LaunchedEffect(story.id, story.kind, story.keyEnvelope) {
      // File IO + bitmap decode off the main thread: doing
      // this in composition made the story grid stutter.
      // The media file itself is prefetched when the feed
      // loads, so this normally just decodes from disk.
      kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
<<<<<<< HEAD
        // The feed prefetch may still be downloading (or a
        // transient network failure hit it): retry a few
        // times with a growing pause instead of leaving a
        // blank tile until the tab is reopened.
        var attempt = 0
        while (image == null && attempt < 4 &&
            (story.kind == "photo" || story.kind == "video")
        ) {
          if (attempt > 0) delay(700L * attempt)
          attempt++
          if (story.kind == "photo") {
            ensureStoryMedia(context, story, api, token, repository)?.let { file ->
                image = BitmapFactory.decodeFile(file.absolutePath)
                // An undecodable file would fail every retry
                // the same way; drop it so the next attempt
                // downloads a fresh copy.
                if (image == null) runCatching { file.delete() }
            }
          } else if (story.kind == "video") {
=======
        if (story.kind == "photo") {
            ensureStoryMedia(context, story, api, token, repository)?.let { file ->
                image = BitmapFactory.decodeFile(file.absolutePath)
            }
        } else if (story.kind == "video") {
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            val thumbFile = File(storyDir(context), "story_${story.id}_thumb.jpg")
            if (thumbFile.exists()) image = BitmapFactory.decodeFile(thumbFile.absolutePath)
            else {
                // Encrypted videos have no server thumbnail; take
                // a frame from the decrypted file instead.
                ensureStoryMedia(context, story, api, token, repository)?.let { videoFile ->
                    val retriever = android.media.MediaMetadataRetriever()
                    runCatching {
                        retriever.setDataSource(videoFile.absolutePath)
                        image = retriever.getFrameAtTime(0)
                        image?.let { frame ->
                            thumbFile.outputStream().use { frame.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
                        }
                    }
                    retriever.release()
                }
            }
<<<<<<< HEAD
          }
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        }
      }
    }
    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.78f).clip(RoundedCornerShape(18.dp)).background(
                if (story.kind == "text") Brush.linearGradient(listOf(Color(0xFF315C9B), Color(0xFF18335E))) else Brush.linearGradient(listOf(Color.DarkGray, Color(0xFF182230)))
            ).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
<<<<<<< HEAD
            // No thumbnail yet (still loading, or the download
            // failed): the author's picture + kind icon, never
            // a bare empty card.
            if (image == null && story.kind != "text") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AvatarImage(story.author, story.authorName, size = 56.dp)
                    Spacer(Modifier.height(8.dp))
                    Icon(
                        if (story.kind == "video") Icons.Outlined.PlayCircle else Icons.Outlined.Image,
                        null, Modifier.size(22.dp), tint = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
            if (story.kind == "text") {
                if (storyText.isNotBlank()) Text(storyText, color = Color.White, fontSize = 15.sp, maxLines = 8, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp), lineHeight = 20.sp)
                else AvatarImage(story.author, story.authorName, size = 56.dp)
            }
=======
            if (story.kind == "text") Text(storyText, color = Color.White, fontSize = 15.sp, maxLines = 8, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp), lineHeight = 20.sp)
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            if (story.kind == "video") Icon(Icons.Outlined.PlayCircle, null, Modifier.size(30.dp), tint = Color.White)
            if (mine || story.viewed) Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).size(19.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(if (mine) Icons.Outlined.Visibility else Icons.Outlined.Check, null, Modifier.size(12.dp), tint = Color.White)
            }
        }
        Text(if (mine) "Your story" else story.authorName.ifBlank { story.author }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, fontWeight = FontWeight.W600, modifier = Modifier.padding(top = 5.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TextStorySheet(onDismiss: () -> Unit, onPost: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    // The reusable modal with its default raised container,
    // border, drag handle and scrim — no colour override,
    // so the sheet matches every other sheet in the app
    // and follows the theme through the colour variables.
    com.example.app.ui.components.TabutBottomSheet(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.example.app.ui.components.SheetTitle("Text story")
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Text(
                    "${text.length} / 200",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = AppDimens.TextCaption,
                    fontWeight = FontWeight.W600,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        // The writing area sits recessed into the sheet: a
        // card-tone surface with a hairline border, theme
        // text colour and a brand-blue cursor.
        Surface(
            Modifier.fillMaxWidth().padding(top = AppDimens.SpaceMd).heightIn(min = 120.dp),
            shape = RoundedCornerShape(AppDimens.RadiusLg),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it.take(200) },
                modifier = Modifier.fillMaxWidth().padding(AppDimens.SpaceLg),
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, lineHeight = 22.sp),
                cursorBrush = SolidColor(TabutColors.Blue),
                decorationBox = { inner ->
                    if (text.isEmpty()) Text("Write your story…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
                    inner()
                },
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = AppDimens.SpaceLg),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.SpaceMd),
        ) {
            Button(
                onClick = onDismiss,
                modifier = Modifier.weight(1f).height(AppDimens.ButtonHeight.scaled()),
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
            ) { Text("Cancel", fontWeight = FontWeight.W700, fontSize = AppDimens.TextBodyLg) }
            com.example.app.ui.components.PillButton(
                text = "Post story",
                onClick = { if (text.isNotBlank()) onPost(text.trim()) },
                enabled = text.isNotBlank(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorySettingsSheet(friends: List<Contact>, prefs: android.content.SharedPreferences, onDismiss: () -> Unit) {
    var audienceFor by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    fun vis(kind: String): String {
        @Suppress("UNUSED_EXPRESSION") refresh
        return prefs.getString("vis_$kind", "friends") ?: "friends"
    }
    com.example.app.ui.components.TabutBottomSheet(onDismiss = onDismiss, padded = false) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Story settings", fontSize = 20.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(horizontal = 20.dp))
            Text(
                "Set who can see each kind of story once — Add to story will use this and stop asking every time.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            SettingRowCard(Icons.Outlined.TextFields, "Text story", "Who can see it: ${audienceLabel(vis("text"))}") { audienceFor = "text" }
            SettingRowCard(Icons.Outlined.Image, "Photo story", "Who can see it: ${audienceLabel(vis("photo"))}") { audienceFor = "photo" }
            SettingRowCard(Icons.Outlined.PlayCircle, "Video story", "Who can see it: ${audienceLabel(vis("video"))}") { audienceFor = "video" }
        }
    }
    audienceFor?.let { kind ->
        AudienceSheet(
            kind = kind,
            friends = friends,
            prefs = prefs,
            onDismiss = { audienceFor = null; refresh++ },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudienceSheet(kind: String, friends: List<Contact>, prefs: android.content.SharedPreferences, onDismiss: () -> Unit) {
    var visibility by remember { mutableStateOf(prefs.getString("vis_$kind", "friends") ?: "friends") }
    var selected by remember { mutableStateOf(prefs.getStringSet("spec_$kind", emptySet()) ?: emptySet()) }
    var pickContacts by remember { mutableStateOf(false) }
    com.example.app.ui.components.TabutBottomSheet(onDismiss = onDismiss, padded = false) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Who can see it?", fontSize = 20.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(horizontal = 20.dp))
            Text("Choose the audience for ${kind} stories.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            Spacer(Modifier.height(8.dp))
            AudienceOption("Friends", "Only your friends can see it", visibility == "friends") {
                visibility = "friends"
                prefs.edit().putString("vis_$kind", "friends").apply()
            }
            AudienceOption("Specific contacts", "Only the contacts you choose", visibility == "specific") {
                visibility = "specific"
                prefs.edit().putString("vis_$kind", "specific").apply()
                pickContacts = true
            }
            if (visibility == "specific") {
                TextButton({ pickContacts = true }, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text("Choose contacts (${selected.size})", color = TabutColors.Blue, fontWeight = FontWeight.W700)
                }
            }
        }
    }
    if (pickContacts) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { pickContacts = false }) {
            com.example.app.ui.components.SheetTitle("Specific contacts")
            LazyColumn(Modifier.heightIn(max = 350.dp)) {
                items(friends) { friend ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            selected = if (friend.username in selected) selected - friend.username else selected + friend.username
                            prefs.edit().putStringSet("spec_$kind", selected).apply()
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(friend.username in selected, { checked ->
                            selected = if (checked) selected + friend.username else selected - friend.username
                            prefs.edit().putStringSet("spec_$kind", selected).apply()
                        })
                        AvatarImage(friend.username, friend.name.ifBlank { friend.username }, size = 36.dp)
                        Text(friend.name.ifBlank { friend.username }, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            com.example.app.ui.components.PillButton("Done", { pickContacts = false }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AudienceOption(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).clickableScale(0.98f, onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.W600, fontSize = 16.sp)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
            if (selected) Icon(Icons.Outlined.CheckCircle, null, tint = TabutColors.Blue, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun StoryViewer(stories: List<Story>, index: Int, session: Session, api: ApiClient, context: android.content.Context, repository: ChatRepository, onIndex: (Int) -> Unit, onClose: () -> Unit) {
    val story = stories[index.coerceIn(0, stories.lastIndex)]
    var bitmap by remember(story.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var videoFile by remember(story.id) { mutableStateOf<File?>(null) }
    var mediaError by remember(story.id) { mutableStateOf<String?>(null) }
    var viewersOpen by remember { mutableStateOf(false) }
    var viewers by remember { mutableStateOf<JSONArray?>(null) }
    var deleteConfirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val storyText = rememberStoryText(story, repository)
    LaunchedEffect(story.id, story.keyEnvelope) {
      kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        // The file was prefetched with the feed, so this is
        // a disk read; the download path only runs for a
        // story whose prefetch has not landed yet.
        if (story.kind == "video") {
            val file = ensureStoryMedia(context, story, api, session.token, repository)
            if (file != null) videoFile = file else mediaError = "Could not load this story."
        } else if (story.kind != "text") {
            val file = ensureStoryMedia(context, story, api, session.token, repository)
            if (file != null) bitmap = BitmapFactory.decodeFile(file.absolutePath)
            else mediaError = "Could not load this story."
        }
        // Warm the next story too, so a tap forward never
        // waits either.
        stories.getOrNull(index + 1)?.let { next ->
            if (next.kind == "photo" || next.kind == "video") {
                ensureStoryMedia(context, next, api, session.token, repository)
            }
        }
        if (!story.author.equals(session.username, true) && !story.viewed) runCatching { api.viewStory(session.token, story.id) }
      }
    }
    Surface(Modifier.fillMaxSize(), color = AppColors.DarkBackground) {
        Box(Modifier.fillMaxSize()) {
            bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            videoFile?.let { file ->
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx -> android.widget.VideoView(ctx).apply { setVideoPath(file.absolutePath); setOnPreparedListener { it.isLooping = true; it.start() } } },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { it.stopPlayback() },
                )
            }
            if (story.kind == "text") Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(TabutColors.Blue, Color(0xFF0059B8)))), contentAlignment = Alignment.Center) {
                Text(storyText, color = Color.White, fontSize = 24.sp, modifier = Modifier.padding(28.dp), lineHeight = 32.sp)
            }
            // Tap zones: right half = next story (past the last
            // one closes the viewer), left half = previous story.
            Box(
                Modifier.fillMaxSize().pointerInput(stories.size, index) {
                    detectTapGestures { offset ->
                        if (offset.x < size.width / 2f) {
                            if (index > 0) onIndex(index - 1)
                        } else {
                            if (index < stories.lastIndex) onIndex(index + 1) else onClose()
                        }
                    }
                },
            )
            // Home already applied the status-bar inset above this
            // screen, so no statusBarsPadding here — it left a
            // blank strip above the header.
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent, Color.Black.copy(alpha = 0.5f)))).padding(top = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClose) { Icon(Icons.Outlined.Close, "Close", tint = Color.White) }
                    AvatarImage(story.author, story.authorName, size = 38.dp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(story.authorName, color = Color.White, fontWeight = FontWeight.Bold)
                        Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(story.createdAt)), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    stories.forEachIndexed { i, _ ->
                        Box(
                            Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp))
                                .background(if (i <= index) Color.White else Color.White.copy(alpha = 0.35f))
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (mediaError != null) Text(mediaError!!, color = Color.White, modifier = Modifier.padding(20.dp))
                // Own-story actions live at the bottom, one on
                // each side: viewers (with the view count) on
                // the left, delete on the right. Dark circles
                // keep them readable over any photo.
                if (story.author.equals(session.username, true)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f))
                                .clickableScale(0.94f) { viewersOpen = true; scope.launch { viewers = runCatching { api.storyViewers(session.token, story.id) }.getOrNull() } }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(Icons.Outlined.Visibility, "Viewers", tint = Color.White, modifier = Modifier.size(21.dp))
                            Text("${story.viewCount}", color = Color.White, fontWeight = FontWeight.W700, fontSize = 14.sp)
                        }
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                                .clickableScale(0.94f) { deleteConfirm = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Delete, "Delete story", tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
        }
    }
    if (viewersOpen) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { viewersOpen = false }) {
            com.example.app.ui.components.SheetTitle("${story.viewCount} views")
            LazyColumn(Modifier.heightIn(max = 350.dp)) {
                val list = viewers
                if (list == null || list.length() == 0) item { Text("No views yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else items(list.length()) { i ->
                    val j = list.getJSONObject(i)
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
<<<<<<< HEAD
                        val viewerUsername = j.optString("username").cleanNull()
                        val viewerName = j.optString("display_name").cleanNull().ifBlank { viewerUsername }
                        AvatarImage(viewerUsername, viewerName, size = 36.dp)
                        Column(Modifier.padding(start = 10.dp)) { Text(viewerName); Text("@$viewerUsername", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
=======
                        AvatarImage(j.optString("username"), j.optString("display_name").ifBlank { j.optString("username") }, size = 36.dp)
                        Column(Modifier.padding(start = 10.dp)) { Text(j.optString("display_name").ifBlank { j.optString("username") }); Text("@${j.optString("username")}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            com.example.app.ui.components.PillButton("Close", { viewersOpen = false }, Modifier.fillMaxWidth())
        }
    }
    if (deleteConfirm) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { deleteConfirm = false }) {
            com.example.app.ui.components.SheetTitle("Delete story?")
            Text("This story will be removed for everyone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Surface(
                color = MaterialTheme.colorScheme.error,
                shape = RoundedCornerShape(com.example.app.ui.theme.AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) {
                    scope.launch { runCatching { api.deleteStory(session.token, story.id) }; deleteConfirm = false; onClose() }
                },
            ) {
                Text("Delete", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
            }
            TextButton(onClick = { deleteConfirm = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
}
