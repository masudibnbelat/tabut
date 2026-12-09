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
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.GifBox
import androidx.compose.material.icons.outlined.Image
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

enum class AttachmentChoice { PHOTO, VIDEO, DRAWING, DOCUMENT, STICKER, GIF }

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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                AttachmentTile(Icons.Outlined.Image, "Photo", AttachmentChoice.PHOTO, onChoice)
                AttachmentTile(Icons.Outlined.Videocam, "Video", AttachmentChoice.VIDEO, onChoice)
                AttachmentTile(Icons.Outlined.Brush, "Drawing", AttachmentChoice.DRAWING, onChoice)
            }
            Spacer(Modifier.padding(top = 18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                AttachmentTile(Icons.Outlined.Description, "Document", AttachmentChoice.DOCUMENT, onChoice)
                AttachmentTile(Icons.Outlined.EmojiEmotions, "Sticker", AttachmentChoice.STICKER, onChoice)
                AttachmentTile(Icons.Outlined.GifBox, "GIF", AttachmentChoice.GIF, onChoice)
            }
        }
    }
}

@Composable
private fun AttachmentTile(icon: ImageVector, label: String, choice: AttachmentChoice, onChoice: (AttachmentChoice) -> Unit) {
    Column(Modifier.width(92.dp).clickableScale(0.94f) { onChoice(choice) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(76.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, Modifier.size(30.dp), tint = TabutColors.Blue) }
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.W600, modifier = Modifier.padding(top = 8.dp))
    }
}
