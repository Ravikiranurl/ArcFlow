package com.arcflow.archiver.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arcflow.archiver.data.model.FileCategory

@Composable
fun FileTypeBadge(
    category: FileCategory,
    selected: Boolean = false,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg, icon) = when (category) {
        FileCategory.FOLDER -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, Icons.Rounded.Folder)
        FileCategory.ARCHIVE -> Triple(scheme.tertiaryContainer, scheme.onTertiaryContainer, Icons.Rounded.FolderZip)
        FileCategory.APK -> Triple(Color(0xFFD7F5DC), Color(0xFF0A5223), Icons.Rounded.Android)
        FileCategory.IMAGE -> Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, Icons.Rounded.Image)
        FileCategory.VIDEO -> Triple(scheme.errorContainer.copy(alpha = 0.72f), scheme.onErrorContainer, Icons.Rounded.VideoFile)
        FileCategory.AUDIO -> Triple(scheme.tertiaryContainer.copy(alpha = 0.8f), scheme.onTertiaryContainer, Icons.Rounded.AudioFile)
        FileCategory.PDF -> Triple(scheme.errorContainer, scheme.onErrorContainer, Icons.Rounded.PictureAsPdf)
        FileCategory.DOCUMENT -> Triple(scheme.primaryContainer.copy(alpha = 0.75f), scheme.onPrimaryContainer, Icons.Rounded.Description)
        FileCategory.CODE -> Triple(scheme.surfaceContainerHighest, scheme.onSurface, Icons.Rounded.Code)
        FileCategory.FONT -> Triple(scheme.secondaryContainer.copy(alpha = 0.75f), scheme.onSecondaryContainer, Icons.Rounded.FontDownload)
        FileCategory.OTHER -> Triple(scheme.surfaceContainerHigh, scheme.onSurfaceVariant, Icons.AutoMirrored.Rounded.InsertDriveFile)
    }

    val targetBg = if (selected) scheme.primary else bg
    val targetFg = if (selected) scheme.onPrimary else fg
    val targetIcon: ImageVector = if (selected) Icons.Rounded.Check else icon

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(if (size >= 44.dp) 14.dp else 10.dp))
            .background(targetBg),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.7f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.7f)) },
            label = "FileBadgeSelection"
        ) { isSelected ->
            Icon(
                imageVector = if (isSelected) Icons.Rounded.Check else targetIcon,
                contentDescription = null,
                tint = targetFg,
                modifier = Modifier.size(size * 0.54f)
            )
        }
    }
}
