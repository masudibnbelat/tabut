package com.example.app.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.TabutColors

enum class AttachmentChoice { PHOTO, VIDEO, DRAWING, DOCUMENT, STICKER, CONTACTS, TEXT_REPEATER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentMenu(onDismiss: () -> Unit, onChoice: (AttachmentChoice) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) },
    ) {
        Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
            // GIFs need no tile of their own: they come through
            // Photo, the paste chip and the keyboard.
            Row(Modifier.fillMaxWidth()) {
                AttachmentTile(Icons.Outlined.Image, "Photo", AttachmentChoice.PHOTO, onChoice, Modifier.weight(1f))
                AttachmentTile(Icons.Outlined.Videocam, "Video", AttachmentChoice.VIDEO, onChoice, Modifier.weight(1f))
                AttachmentTile(Icons.Outlined.Brush, "Drawing", AttachmentChoice.DRAWING, onChoice, Modifier.weight(1f))
            }
            Spacer(Modifier.padding(top = 20.dp))
            Row(Modifier.fillMaxWidth()) {
                AttachmentTile(Icons.Outlined.Description, "Document", AttachmentChoice.DOCUMENT, onChoice, Modifier.weight(1f))
                AttachmentTile(Icons.Outlined.EmojiEmotions, "Sticker", AttachmentChoice.STICKER, onChoice, Modifier.weight(1f))
                AttachmentTile(Icons.Outlined.Contacts, "Contacts", AttachmentChoice.CONTACTS, onChoice, Modifier.weight(1f))
            }
            Spacer(Modifier.padding(top = 20.dp))
            Row(Modifier.fillMaxWidth()) {
                AttachmentTile(Icons.Outlined.Repeat, "Text repeater", AttachmentChoice.TEXT_REPEATER, onChoice, Modifier.weight(1f))
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AttachmentTile(icon: ImageVector, label: String, choice: AttachmentChoice, onChoice: (AttachmentChoice) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clickableScale(0.94f) { onChoice(choice) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(66.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, Modifier.size(28.dp), tint = TabutColors.Blue) }
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.W600, modifier = Modifier.padding(top = 7.dp))
    }
}
