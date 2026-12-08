package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.FolderWithStats
import com.example.core.database.TagMetadata
import com.example.core.storage.DocumentStorageManager
import com.example.core.updater.ResolvedReleaseUpdate
import com.example.core.updater.UpdateUiState
import com.example.core.updater.VerificationCheckItem
import com.example.core.updater.VerificationStepStatus
import com.example.ui.SuccessEvent
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

// Brand mark & wordmark live in MScanBrandMark.kt

/**
 * Signature smoked-glass obsidian folio summary card for Project Files and My Scans on Home,
 * accented by a subtle Signal Orange folded-corner atmospheric glow and specular bevel.
 */
@Composable
fun GlassFolderSummaryCard(
    folders: List<FolderWithStats>,
    onFolderClick: (FolderWithStats) -> Unit,
    onCreateFolderClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val baseTop = if (ext.isDark) Color(0xCC1E293E) else Color(0xED172133)
    val baseBottom = if (ext.isDark) Color(0xBA111827) else Color(0xF00F172A)
    val specularRim = remember(ext.isDark) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (ext.isDark) 0.30f else 0.24f),
                Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.05f)
            )
        )
    }
    val cornerGlowTint = ext.actionAccent.copy(alpha = if (ext.isDark) 0.18f else 0.16f)
    val heroFg = com.example.ui.theme.MScanPaper
    val heroSubtleFg = com.example.ui.theme.MScanMutedDark
    val heroChipBg = Color.White.copy(alpha = 0.11f)
    val heroChipBorder = Color.White.copy(alpha = 0.18f)
    val heroDivider = Color.White.copy(alpha = 0.12f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = MScanRadii.HeroShape,
                ambientColor = ext.glassShadow,
                spotColor = ext.glassShadow
            )
            .clip(MScanRadii.HeroShape)
            .drawWithCache {
                val folioBase = Brush.verticalGradient(colors = listOf(baseTop, baseBottom))
                val cornerGlow = Brush.radialGradient(
                    colors = listOf(cornerGlowTint, Color.Transparent),
                    center = Offset(size.width * 0.94f, size.height * 0.06f),
                    radius = (size.maxDimension * 0.62f).coerceAtLeast(1f)
                )
                onDrawBehind {
                    drawRect(folioBase)
                    drawRect(cornerGlow)
                }
            }
            .border(1.dp, specularRim, MScanRadii.HeroShape)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            if (folders.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Folders",
                        style = MaterialTheme.typography.titleMedium,
                        color = heroFg
                    )
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(MScanRadii.PillShape)
                            .background(heroChipBg)
                            .border(1.dp, heroChipBorder, MScanRadii.PillShape)
                            .pressScale(onClick = onCreateFolderClick)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("home_add_folder_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(MScanIcons.Plus, "New folder", tint = heroFg, modifier = Modifier.size(15.dp))
                        Text("New", style = MaterialTheme.typography.labelMedium, color = heroFg)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "No folders yet. Create one to organize Project Files and My Scans.",
                    style = MaterialTheme.typography.bodySmall,
                    color = heroSubtleFg
                )
            } else {
                val orderedFolders = remember(folders) {
                    folders.sortedBy { f ->
                        when {
                            f.name.equals("Project Files", ignoreCase = true) -> 0
                            f.name.equals("My Scans", ignoreCase = true) -> 1
                            else -> 2
                        }
                    }
                }
                orderedFolders.take(3).forEachIndexed { idx, folder ->
                    if (idx > 0) {
                        HorizontalDivider(
                            color = heroDivider,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(MScanRadii.SmallShape)
                            .pressScale { onFolderClick(folder) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                .background(heroChipBg)
                                .border(1.dp, heroChipBorder, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = MScanIcons.Library,
                                contentDescription = folder.name,
                                tint = heroFg,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                color = heroFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${folder.documentCount} ${if (folder.documentCount == 1) "file" else "files"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = heroSubtleFg
                            )
                        }
                        Text(
                            text = DocumentStorageManager.formatBytes(folder.totalSizeBytes),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = heroFg
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(MScanRadii.PillShape)
                            .background(heroChipBg)
                            .border(1.dp, heroChipBorder, MScanRadii.PillShape)
                            .pressScale(onClick = onCreateFolderClick)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("home_add_folder_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(MScanIcons.Plus, "New folder", tint = heroFg, modifier = Modifier.size(14.dp))
                        Text("New folder", style = MaterialTheme.typography.labelMedium, color = heroFg)
                    }
                }
            }
        }
    }
}

/**
 * Glass file card matching HTML .file.glass with 56dp icon box, lime pill type badge,
 * animated spring-popping star button, and spring glass file menu popover.
 */
@Composable
fun DocumentItemCard(
    document: DocumentEntity,
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRenameClick: () -> Unit,
    onEditTagsClick: (() -> Unit)? = null,
    onShareClick: () -> Unit,
    onOcrClick: () -> Unit,
    onAiClick: () -> Unit,
    onMoveClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    var menuExpanded by remember { mutableStateOf(false) }
    val starScale = remember { Animatable(1f) }
    var lastFavState by remember { mutableStateOf(document.isFavorite) }

    LaunchedEffect(document.isFavorite) {
        if (document.isFavorite != lastFavState) {
            lastFavState = document.isFavorite
            if (document.isFavorite && !reducedMotion) {
                starScale.snapTo(0.82f)
                starScale.animateTo(1.32f, tween(130))
                starScale.animateTo(1f, MScanMotion.popSpring())
            }
        }
    }

    val dateStr = remember(document.updatedAt) {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(document.updatedAt))
    }

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(onClick = onClick)
            .testTag("doc_card_${document.id}"),
        shape = MScanRadii.CardShape,
        fillColor = if (isSelected) ext.selectedTint.copy(alpha = if (ext.isDark) 0.45f else 0.78f) else null,
        borderColor = if (isSelected) ext.actionAccent else null,
        borderWidth = if (isSelected) 1.5.dp else 1.dp,
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 56dp rounded file type icon / thumbnail (.fic)
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                    .background(ext.glassEdge),
                contentAlignment = Alignment.Center
            ) {
                val thumbFile = document.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = document.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = when (document.typeEnum) {
                            DocumentFileType.PDF -> MScanIcons.Pdf
                            DocumentFileType.JPG, DocumentFileType.PNG -> MScanIcons.Image
                            else -> MScanIcons.Document
                        },
                        contentDescription = document.typeEnum.label,
                        tint = ext.actionAccent,
                        modifier = Modifier.size(23.dp)
                    )
                }
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) ext.actionAccent else Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(MScanIcons.Check, null, tint = ext.onActionAccent, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = MScanRadii.PillShape,
                        color = ext.selectedTint
                    ) {
                        Text(
                            text = document.typeEnum.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.onSelectedTint,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${DocumentStorageManager.formatBytes(document.fileSizeBytes)}, $dateStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val docTags = document.tagList
                if (docTags.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        docTags.take(3).forEach { tag ->
                            Surface(
                                shape = MScanRadii.PillShape,
                                color = ext.glassEdge
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.Tag,
                                        contentDescription = null,
                                        tint = ext.actionAccent,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = tag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (docTags.size > 3) {
                            Text(
                                text = "+${docTags.size - 3}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onFavoriteClick,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (document.isFavorite) MScanIcons.StarFilled else MScanIcons.StarOutline,
                    contentDescription = if (document.isFavorite) "Remove star" else "Star file",
                    tint = if (document.isFavorite) ext.actionAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer {
                            scaleX = starScale.value
                            scaleY = starScale.value
                        }
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("doc_menu_btn_${document.id}")
                ) {
                    Icon(
                        imageVector = MScanIcons.MoreVertical,
                        contentDescription = "File menu",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }

                if (menuExpanded) {
                    GlassFileMenuPopover(
                        onDismiss = { menuExpanded = false },
                        onExtractOcr = { menuExpanded = false; onOcrClick() },
                        onAiSummary = { menuExpanded = false; onAiClick() },
                        onRename = { menuExpanded = false; onRenameClick() },
                        onEditTags = onEditTagsClick?.let { cb -> { menuExpanded = false; cb() } },
                        onMoveToFolder = { menuExpanded = false; onMoveClick() },
                        onDuplicate = { menuExpanded = false; onDuplicateClick() },
                        onShare = { menuExpanded = false; onShareClick() },
                        onMoveToTrash = { menuExpanded = false; onDeleteClick() }
                    )
                }
            }
        }
    }
}

/**
 * Screen 4: Glass popover file menu that springs open from the three-dot button.
 */
@Composable
fun GlassFileMenuPopover(
    onDismiss: () -> Unit,
    onExtractOcr: () -> Unit,
    onAiSummary: () -> Unit,
    onRename: () -> Unit,
    onEditTags: (() -> Unit)? = null,
    onMoveToFolder: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onMoveToTrash: () -> Unit
) {
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    val animScale = remember { Animatable(if (reducedMotion) 1f else 0.86f) }
    val animAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            animAlpha.animateTo(1f, tween(140))
        }
    }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            animScale.animateTo(1f, MScanMotion.menuSpring())
        }
    }

    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(-8, 48),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            shadowElevation = 18.dp,
            modifier = Modifier
                .widthIn(min = 228.dp, max = 264.dp)
                .graphicsLayer {
                    scaleX = animScale.value
                    scaleY = animScale.value
                    alpha = animAlpha.value
                    transformOrigin = TransformOrigin(0.92f, 0.05f)
                }
                .testTag("glass_file_menu_popover")
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                FileMenuRow(MScanIcons.OcrText, "Extract OCR text", onClick = onExtractOcr)
                FileMenuRow(MScanIcons.Sparkle, "AI summary and Ask AI", onClick = onAiSummary)
                HorizontalDivider(color = ext.glassBorder, modifier = Modifier.padding(vertical = 4.dp, horizontal = 14.dp))
                FileMenuRow(MScanIcons.Edit, "Rename", onClick = onRename)
                if (onEditTags != null) {
                    FileMenuRow(MScanIcons.Tag, "Edit tags", onClick = onEditTags)
                }
                FileMenuRow(MScanIcons.Library, "Move to folder", onClick = onMoveToFolder)
                FileMenuRow(MScanIcons.Duplicate, "Duplicate", onClick = onDuplicate)
                FileMenuRow(MScanIcons.Share, "Share", onClick = onShare)
                HorizontalDivider(color = ext.glassBorder, modifier = Modifier.padding(vertical = 4.dp, horizontal = 14.dp))
                FileMenuRow(
                    icon = MScanIcons.Trash,
                    label = "Move to trash",
                    tint = MaterialTheme.colorScheme.error,
                    onClick = onMoveToTrash
                )
            }
        }
    }
}

@Composable
private fun FileMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Polished glass success modal with scalloped lime badge and pill action button.
 */
@Composable
fun MScanSuccessDialog(
    event: SuccessEvent,
    onDismiss: () -> Unit,
    onOpenDocument: ((Long) -> Unit)? = null,
    onAskAi: ((Long) -> Unit)? = null
) {
    val ext = LocalMScanColors.current
    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            shadowElevation = 20.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerR = size.minDimension * 0.48f
                        val innerR = size.minDimension * 0.40f
                        val lobes = 10
                        val path = Path()
                        for (i in 0 until lobes * 2) {
                            val angle = (i * Math.PI / lobes).toFloat()
                            val r = if (i % 2 == 0) outerR else innerR
                            val x = cx + r * cos(angle)
                            val y = cy + r * sin(angle)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        path.close()
                        drawPath(path, color = ext.selectedTint)
                    }
                    Icon(
                        imageVector = MScanIcons.Check,
                        contentDescription = "Success",
                        tint = ext.onSelectedTint,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = event.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))

                if (event.documentId != null && onAskAi != null) {
                    Button(
                        onClick = {
                            onDismiss()
                            onAskAi(event.documentId)
                        },
                        shape = MScanRadii.PillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ext.selectedTint,
                            contentColor = ext.onSelectedTint
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("success_dialog_ask_ai_button")
                    ) {
                        Icon(MScanIcons.Sparkle, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Ask AI about this file", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (event.documentId != null && onOpenDocument != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenDocument(event.documentId)
                        },
                        shape = MScanRadii.PillShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Open document", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Button(
                    onClick = onDismiss,
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("success_dialog_done_button")
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * In-app GitHub release update verification dialog (4-step security checklist).
 */
@Composable
fun UpdateVerificationDialog(
    state: UpdateUiState,
    installedVersion: String,
    githubRepoDisplay: String,
    onCheckAgain: () -> Unit,
    onDownload: (ResolvedReleaseUpdate) -> Unit,
    onInstallApk: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalMScanColors.current
    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            shadowElevation = 20.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MScanAppBadge(size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("App updates", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = githubRepoDisplay,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(MScanIcons.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(Modifier.height(16.dp))

                when (state) {
                    is UpdateUiState.Idle, is UpdateUiState.Checking -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                                color = ext.actionAccent
                            )
                            Spacer(Modifier.width(12.dp))
                            Text("Checking GitHub releases...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    is UpdateUiState.UpToDate -> {
                        Surface(
                            shape = MScanRadii.SmallShape,
                            color = ext.selectedTint,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    MScanIcons.CheckCircle,
                                    contentDescription = "Up to date",
                                    tint = ext.onSelectedTint,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        "You are up to date",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ext.onSelectedTint
                                    )
                                    Text(
                                        "Installed version: v${state.installedVersion}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.onSelectedTint.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onDismiss,
                            shape = MScanRadii.PillShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text("Close") }
                    }

                    is UpdateUiState.Error -> {
                        GlassErrorCard(
                            title = "Update check failed",
                            message = state.message,
                            fixLabel = "Try again",
                            onFix = onCheckAgain
                        )
                        Spacer(Modifier.height(10.dp))
                        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text("Close")
                        }
                    }

                    is UpdateUiState.Available -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(12.dp))
                        VerificationChecklistRows(
                            items = listOf(
                                VerificationCheckItem("size", "File size verified", status = VerificationStepStatus.PENDING),
                                VerificationCheckItem("sha", "SHA-256 matches release checksum", status = VerificationStepStatus.PENDING),
                                VerificationCheckItem("pkg", "Package: com.meyastra.mscan ${state.release.tagName}", status = VerificationStepStatus.PENDING),
                                VerificationCheckItem("sig", "Signing certificate matches installed app", status = VerificationStepStatus.PENDING)
                            )
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { onDownload(state.release) },
                            shape = MScanRadii.PillShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("update_download_button")
                        ) {
                            Icon(MScanIcons.Update, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download update (${DocumentStorageManager.formatBytes(state.release.apkAsset.size)})")
                        }
                    }

                    is UpdateUiState.Downloading -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Downloading ${state.release.apkAsset.name}... ${(state.progress * 100).toInt()}%",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(MScanRadii.PillShape)
                        )
                    }

                    is UpdateUiState.Verifying -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Verifying APK integrity and signature...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    is UpdateUiState.ReadyToInstall -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(12.dp))
                        VerificationChecklistRows(items = state.report.allItems)
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { onInstallApk(state.apkFile) },
                            shape = MScanRadii.PillShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("update_install_button")
                        ) {
                            Icon(MScanIcons.Update, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Install update")
                        }
                    }

                    is UpdateUiState.VerificationFailed -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(12.dp))
                        VerificationChecklistRows(items = state.report.allItems)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = state.report.failureSummary ?: "Verification failed. Installation blocked.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = MScanRadii.PillShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text("Close") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseMetadataCard(
    installedVersion: String,
    release: ResolvedReleaseUpdate
) {
    Surface(
        shape = MScanRadii.SmallShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Installed: v$installedVersion", style = MaterialTheme.typography.labelMedium)
                Text(
                    "Latest: ${release.tagName}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (release.publishedAt.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "Released ${release.publishedAt} • ${DocumentStorageManager.formatBytes(release.apkAsset.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = release.releaseNotes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun VerificationChecklistRows(
    items: List<VerificationCheckItem>,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEach { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                when (item.status) {
                    VerificationStepStatus.VERIFIED -> Icon(
                        imageVector = MScanIcons.CheckCircle,
                        contentDescription = "Verified",
                        tint = ext.verifiedGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    VerificationStepStatus.FAILED -> Icon(
                        imageVector = MScanIcons.AlertCircle,
                        contentDescription = "Failed",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                    VerificationStepStatus.CHECKING -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    VerificationStepStatus.PENDING -> Icon(
                        imageVector = MScanIcons.CheckCircle,
                        contentDescription = "Pending",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (item.status == VerificationStepStatus.VERIFIED) FontWeight.Medium else FontWeight.Normal
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (item.detail.isNotBlank()) {
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.status == VerificationStepStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Finger-drawn e-signature pad exporting a transparent PNG bitmap.
 */
@Composable
fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSignatureSaved: (Bitmap) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasWidthPx by remember { mutableStateOf(600f) }
    var canvasHeightPx by remember { mutableStateOf(280f) }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Draw signature", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Sign inside the box below to stamp onto your PDF.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(MScanRadii.SmallShape)
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, MScanRadii.SmallShape)
                        .onSizeChanged {
                            if (it.width > 0 && it.height > 0) {
                                canvasWidthPx = it.width.toFloat()
                                canvasHeightPx = it.height.toFloat()
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start -> currentStroke = listOf(start) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke = currentStroke + change.position
                                },
                                onDragEnd = {
                                    if (currentStroke.size > 1) strokes.add(currentStroke)
                                    currentStroke = emptyList()
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val allStrokes = strokes + listOf(currentStroke)
                        allStrokes.forEach { pts ->
                            if (pts.size > 1) {
                                val path = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                }
                                drawPath(
                                    path = path,
                                    color = Color(0xFF17191A),
                                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { strokes.clear(); currentStroke = emptyList() },
                        shape = MScanRadii.PillShape,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Clear") }
                    Button(
                        onClick = {
                            val w = canvasWidthPx.toInt().coerceAtLeast(300)
                            val h = canvasHeightPx.toInt().coerceAtLeast(160)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val c = AndroidCanvas(bmp)
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = AndroidColor.parseColor("#17191A")
                                strokeWidth = 7f
                                style = Paint.Style.STROKE
                                strokeCap = Paint.Cap.ROUND
                                strokeJoin = Paint.Join.ROUND
                            }
                            strokes.forEach { pts ->
                                if (pts.size > 1) {
                                    val p = AndroidPath().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                    }
                                    c.drawPath(p, paint)
                                }
                            }
                            onSignatureSaved(bmp)
                        },
                        enabled = strokes.isNotEmpty(),
                        shape = MScanRadii.PillShape,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Use signature") }
                }
            }
        }
    }
}

/**
 * Reusable metadata tag picker supporting quick presets, existing library tags,
 * and custom user-typed tags.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagSelectorSection(
    selectedTags: List<String>,
    availableTags: List<String>,
    onTagsChanged: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    var customTagInput by remember { mutableStateOf("") }
    val allCandidateTags = remember(availableTags, selectedTags) {
        TagMetadata.normalizeTagList(selectedTags + availableTags)
    }

    fun submitCustomTag() {
        val updated = TagMetadata.addCustomTag(selectedTags, customTagInput)
        if (updated != selectedTags) {
            onTagsChanged(updated)
        }
        customTagInput = ""
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Metadata tags", style = MaterialTheme.typography.labelLarge)
            if (selectedTags.isNotEmpty()) {
                Text(
                    text = "${selectedTags.size} selected",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.actionAccent
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = customTagInput,
                onValueChange = { customTagInput = it },
                placeholder = { Text("Add tag (e.g. Work, Receipt)") },
                singleLine = true,
                shape = MScanRadii.SmallShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submitCustomTag() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("custom_tag_input")
            )
            Button(
                onClick = { submitCustomTag() },
                enabled = TagMetadata.normalizeTag(customTagInput).isNotEmpty(),
                shape = MScanRadii.PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ext.selectedTint,
                    contentColor = ext.onSelectedTint
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("add_custom_tag_button")
            ) {
                Text("Add")
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            allCandidateTags.forEach { tag ->
                val isSelected = selectedTags.any { it.equals(tag, ignoreCase = true) }
                Row(
                    modifier = Modifier
                        .clip(MScanRadii.PillShape)
                        .background(if (isSelected) ext.selectedTint else ext.glassSurface)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) ext.selectedTint else ext.glassBorder,
                            shape = MScanRadii.PillShape
                        )
                        .clickable { onTagsChanged(TagMetadata.toggleTag(selectedTags, tag)) }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .testTag("tag_chip_${TagMetadata.normalizedKey(tag)}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isSelected) MScanIcons.Check else MScanIcons.Tag,
                        contentDescription = null,
                        tint = if (isSelected) ext.onSelectedTint else ext.actionAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

/**
 * Dialog for editing searchable metadata tags on any existing document.
 */
@Composable
fun GlassEditTagsDialog(
    documentName: String,
    initialTags: List<String>,
    availableTags: List<String>,
    onDismiss: () -> Unit,
    onSaveTags: (List<String>) -> Unit
) {
    val ext = LocalMScanColors.current
    var currentTags by remember(initialTags) {
        mutableStateOf(TagMetadata.normalizeTagList(initialTags))
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            shadowElevation = 20.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Document tags", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = documentName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(MScanIcons.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
                    }
                }

                TagSelectorSection(
                    selectedTags = currentTags,
                    availableTags = availableTags,
                    onTagsChanged = { currentTags = it }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = MScanRadii.PillShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onSaveTags(currentTags) },
                        shape = MScanRadii.PillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ext.actionAccent,
                            contentColor = ext.onActionAccent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_document_tags_button")
                    ) {
                        Text("Save tags")
                    }
                }
            }
        }
    }
}

