package com.example.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.app.ui.components.EmptyIllustration
import com.example.app.ui.components.ListRowCard
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.SearchPill
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.scaled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One phone contact with every number it carries. */
data class PhoneContact(val id: Long, val name: String, val phones: List<String>, val photoUri: Uri?)

/**
 * Contacts manager, the same shape as the photo/video
 * managers: permission gate, search, then the phone's
 * contacts. Tapping one sends it as a contact card.
 */
@Composable
fun ContactsManagerScreen(onBack: () -> Unit, onPick: (PhoneContact) -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var contacts by remember { mutableStateOf<List<PhoneContact>?>(null) }
    var query by remember { mutableStateOf("") }

    BackHandler { onBack() }

    LaunchedEffect(granted) {
        if (granted) {
            contacts = withContext(Dispatchers.IO) { loadPhoneContacts(context) }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
        Row(
            // Inbox overlay: no scaffold above, clear the status bar.
            Modifier.statusBarsPadding().fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", Modifier.size(AppDimens.IconLg.scaled()))
            }
            Text("Contacts", fontSize = AppDimens.TextTitle.scaled(), fontWeight = FontWeight.W700)
        }
        if (!granted) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(horizontal = 36.dp),
                ) {
                    EmptyIllustration(
                        icon = Icons.Outlined.Contacts,
                        title = "Allow contacts access",
                        subtitle = "Tabut needs access to your contacts to show them here.",
                    )
                    PillButton("Allow access", { launcher.launch(Manifest.permission.READ_CONTACTS) }, Modifier.fillMaxWidth(0.7f))
                }
            }
            return@Column
        }
        SearchPill(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search contacts",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val loaded = contacts
        when {
            loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TabutColors.Blue)
            }
            loaded.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyIllustration(
                    icon = Icons.Outlined.Contacts,
                    title = "No contacts found",
                    subtitle = "This phone has no contacts with a number yet.",
                )
            }
            else -> {
                val filtered = if (query.isBlank()) loaded else loaded.filter {
                    it.name.contains(query.trim(), ignoreCase = true) ||
                        it.phones.any { phone -> phone.contains(query.trim()) }
                }
                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No contacts match \"$query\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
                    ) {
                        items(filtered, key = { it.id }) { contact ->
                            ListRowCard(
                                title = contact.name,
                                subtitle = if (contact.phones.size == 1) contact.phones.first()
                                else "${contact.phones.first()}  ·  +${contact.phones.size - 1} more",
                                onClick = { onPick(contact) },
                                leading = {
                                    Box(
                                        Modifier.size(52.dp).clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (contact.photoUri != null) {
                                            AsyncImage(
                                                model = contact.photoUri,
                                                contentDescription = contact.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Text(
                                                contact.name.trim().firstOrNull()?.uppercase() ?: "?",
                                                fontSize = 20.sp,
                                                fontWeight = FontWeight.W700,
                                                color = TabutColors.Blue,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Every contact that has at least one number, grouped by
 * contact so multi-number contacts send as one card. */
private fun loadPhoneContacts(context: android.content.Context): List<PhoneContact> {
    val byId = LinkedHashMap<Long, PhoneContact>()
    val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER,
        ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
    )
    runCatching {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC",
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val photoIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
            while (cursor.moveToNext()) {
                val id = if (idIndex >= 0) cursor.getLong(idIndex) else continue
                val name = (if (nameIndex >= 0) cursor.getString(nameIndex) else null)?.trim().orEmpty()
                val number = (if (numberIndex >= 0) cursor.getString(numberIndex) else null)?.trim().orEmpty()
                if (name.isBlank() || number.isBlank()) continue
                val photo = (if (photoIndex >= 0) cursor.getString(photoIndex) else null)
                    ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                val existing = byId[id]
                byId[id] = if (existing == null) {
                    PhoneContact(id, name, listOf(number), photo)
                } else {
                    existing.copy(
                        phones = if (number in existing.phones) existing.phones else existing.phones + number,
                        photoUri = existing.photoUri ?: photo,
                    )
                }
            }
        }
    }
    return byId.values.sortedBy { it.name.lowercase() }
}
