package com.example.ui.files

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.storage.DocumentStorageManager
import com.example.ui.components.GlassFileMenuPopover
import com.example.ui.components.MScanIcons
import com.example.ui.theme.LibraryType
import com.example.ui.theme.LocalLibraryColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CardEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Wrapper applying:
 * 1) One-time staggered rise-in animation on first load only
 * 2) Shrink + fade exit animation when a card is being deleted
 */
@Composable
fun LibraryCardMotionWrapper(
    index: Int,
    animateFirstLoad: Boolean,
    isDeleting: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val enterAlpha = remember { Animatable(if (!animateFirstLoad || reducedMotion) 1f else 0f) }
    val enterOffsetY = remember { Animatable(if (!animateFirstLoad || reducedMotion) 0f else 28f) }

    LaunchedEffect(Unit) {
        if (animateFirstLoad && !reducedMotion) {
            delay((index.coerceAtMost(8)) * 40L)
            launch { enterAlpha.animateTo(1f, tween(240, easing = CardEaseOut)) }
            launch { enterOffsetY.animateTo(0f, tween(280, easing = CardEaseOut)) }
        }
    }

    val deleteScale by animateFloatAsState(
        targetValue = if (isDeleting) 0.84f else 1f,
        animationSpec = tween(if (reducedMotion) 0 else 210, easing = CardEaseOut),
        label = "delete_scale"
    )
    val deleteAlpha by animateFloatAsState(
        targetValue = if (isDeleting) 0f else 1f,
        animationSpec = tween(if (reducedMotion) 0 else 190, easing = CardEaseOut),
        label = "delete_alpha"
    )

    Box(
        modifier = modifier.graphicsLayer {
            alpha = enterAlpha.value * deleteAlpha
            translationY = enterOffsetY.value
            scaleX = deleteScale
            scaleY = deleteScale
        }
    ) {
        content()
    }
}

/**
 * List-mode file card matching the HTML spec:
 * - 22dp card radius, 14dp thumbnail radius, Figtree 16sp/14sp/12sp type
 * - Pop-in selection checkbox in select mode
 * - Spring-scaled star toggle button
 * - Existing 3-dot file actions menu preserved
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryListFileCard(
    document: DocumentEntity,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRenameClick: () -> Unit,
    onEditTagsClick: () -> Unit,
    onShareClick: () -> Unit,
    onOcrClick: () -> Unit,
    onAiClick: () -> Unit,
    onMoveClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    val reducedMotion = LocalReducedMotion.current
    var menuExpanded by remember { mutableStateOf(false) }

    val dateStr = remember(document.updatedAt) {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(document.updatedAt))
    }
    val subtitleText = remember(document.fileSizeBytes, document.pageCount, dateStr) {
        val sizeText = DocumentStorageManager.formatBytes(document.fileSizeBytes)
        if (document.typeEnum == DocumentFileType.PDF && document.pageCount > 1) {
            "$sizeText · ${document.pageCount} pages · $dateStr"
        } else {
            "$sizeText · $dateStr"
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isSelected) 8.dp else 3.dp,
                shape = MScanRadii.LibraryCardShape,
                ambientColor = Color.Black.copy(alpha = 0.06f),
                spotColor = Color.Black.copy(alpha = 0.08f)
            )
            .clip(MScanRadii.LibraryCardShape)
            .background(if (isSelected) lib.accT else lib.card)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) lib.acc else lib.line,
                shape = MScanRadii.LibraryCardShape
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag("library_list_card_${document.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(
                visible = selectionMode,
                enter = if (reducedMotion) fadeIn(tween(0)) else (
                    expandHorizontally(tween(200, easing = CardEaseOut)) +
                        scaleIn(spring(dampingRatio = 0.65f, stiffness = 480f), initialScale = 0.4f) +
                        fadeIn(tween(150))
                    ),
                exit = if (reducedMotion) fadeOut(tween(0)) else (
                    shrinkHorizontally(tween(170)) +
                        scaleOut(tween(140), targetScale = 0.5f) +
                        fadeOut(tween(120))
                    )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectionCheckCircle(checked = isSelected)
                    Spacer(Modifier.width(10.dp))
                }
            }

            // 14dp rounded thumbnail
            DocumentThumbnailBox(
                document = document,
                modifier = Modifier.size(56.dp)
            )

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = document.name,
                    style = LibraryType.name,
                    color = lib.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleText,
                    style = LibraryType.subtitle,
                    color = lib.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LibraryTagPill(
                        text = document.typeEnum.label,
                        accent = document.typeEnum == DocumentFileType.PDF
                    )
                    document.tagList.take(2).forEach { tag ->
                        LibraryTagPill(text = "#$tag", accent = false)
                    }
                    if (document.ocrText.isNotBlank()) {
                        LibraryTagPill(text = "OCR", accent = false)
                    }
                }
            }

            if (!selectionMode) {
                SpringStarButton(
                    isFavorite = document.isFavorite,
                    onClick = onFavoriteClick,
                    modifier = Modifier.testTag("library_star_${document.id}")
                )

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("library_more_${document.id}")
                    ) {
                        Icon(
                            imageVector = MScanIcons.MoreVertical,
                            contentDescription = "File options for ${document.name}",
                            tint = lib.sub,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (menuExpanded) {
                        GlassFileMenuPopover(
                            onDismiss = { menuExpanded = false },
                            onExtractOcr = { menuExpanded = false; onOcrClick() },
                            onAiSummary = { menuExpanded = false; onAiClick() },
                            onRename = { menuExpanded = false; onRenameClick() },
                            onEditTags = { menuExpanded = false; onEditTagsClick() },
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
}

/**
 * 2-column grid file card matching the HTML spec (22dp card radius, 14dp thumb radius).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryGridFileCard(
    document: DocumentEntity,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRenameClick: () -> Unit,
    onEditTagsClick: () -> Unit,
    onShareClick: () -> Unit,
    onOcrClick: () -> Unit,
    onAiClick: () -> Unit,
    onMoveClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    val reducedMotion = LocalReducedMotion.current
    var menuExpanded by remember { mutableStateOf(false) }

    val dateStr = remember(document.updatedAt) {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(document.updatedAt))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isSelected) 8.dp else 3.dp,
                shape = MScanRadii.LibraryCardShape,
                ambientColor = Color.Black.copy(alpha = 0.06f),
                spotColor = Color.Black.copy(alpha = 0.08f)
            )
            .clip(MScanRadii.LibraryCardShape)
            .background(if (isSelected) lib.accT else lib.card)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) lib.acc else lib.line,
                shape = MScanRadii.LibraryCardShape
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(11.dp)
            .testTag("library_grid_card_${document.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(122.dp)
            ) {
                DocumentThumbnailBox(
                    document = document,
                    modifier = Modifier.fillMaxSize()
                )

                // Type pill badge top-left
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    LibraryTagPill(
                        text = document.typeEnum.label,
                        accent = document.typeEnum == DocumentFileType.PDF
                    )
                }

                // Pop-in selection checkbox top-right
                androidx.compose.animation.AnimatedVisibility(
                    visible = selectionMode,
                    enter = if (reducedMotion) fadeIn(tween(0)) else (
                        scaleIn(spring(dampingRatio = 0.65f, stiffness = 480f), initialScale = 0.4f) +
                            fadeIn(tween(140))
                        ),
                    exit = if (reducedMotion) fadeOut(tween(0)) else (
                        scaleOut(tween(130), targetScale = 0.5f) + fadeOut(tween(110))
                        ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    SelectionCheckCircle(checked = isSelected)
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = document.name,
                style = LibraryType.name,
                color = lib.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(2.dp))

            Text(
                text = "${DocumentStorageManager.formatBytes(document.fileSizeBytes)} · $dateStr",
                style = LibraryType.subtitle,
                color = lib.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!selectionMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (document.tagList.isNotEmpty()) {
                        LibraryTagPill(
                            text = "#${document.tagList.first()}",
                            accent = false,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    } else {
                        Spacer(Modifier.width(4.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SpringStarButton(
                            isFavorite = document.isFavorite,
                            onClick = onFavoriteClick,
                            modifier = Modifier.testTag("library_grid_star_${document.id}")
                        )
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.MoreVertical,
                                    contentDescription = "File options for ${document.name}",
                                    tint = lib.sub,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            if (menuExpanded) {
                                GlassFileMenuPopover(
                                    onDismiss = { menuExpanded = false },
                                    onExtractOcr = { menuExpanded = false; onOcrClick() },
                                    onAiSummary = { menuExpanded = false; onAiClick() },
                                    onRename = { menuExpanded = false; onRenameClick() },
                                    onEditTags = { menuExpanded = false; onEditTagsClick() },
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
        }
    }
}

@Composable
private fun DocumentThumbnailBox(
    document: DocumentEntity,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    val thumbFile = remember(document.thumbnailPath) {
        document.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
    }
    Box(
        modifier = modifier
            .clip(MScanRadii.LibraryThumbShape)
            .background(lib.bg2)
            .border(1.dp, lib.line, MScanRadii.LibraryThumbShape),
        contentAlignment = Alignment.Center
    ) {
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
                tint = if (document.typeEnum == DocumentFileType.PDF) lib.acc else lib.sub,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun LibraryTagPill(
    text: String,
    accent: Boolean,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    Surface(
        shape = MScanRadii.PillShape,
        color = if (accent) lib.accT else lib.bg2,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = LibraryType.tag,
            color = if (accent) lib.accD else lib.sub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SelectionCheckCircle(
    checked: Boolean,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (checked) lib.acc else lib.card)
            .border(
                width = if (checked) 0.dp else 1.8.dp,
                color = if (checked) Color.Transparent else lib.sub.copy(alpha = 0.55f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = MScanIcons.Check,
                contentDescription = "Selected",
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun SpringStarButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    val reducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }

    IconButton(
        onClick = {
            if (!reducedMotion) {
                scope.launch {
                    scale.snapTo(0.76f)
                    scale.animateTo(
                        targetValue = 1.24f,
                        animationSpec = tween(durationMillis = 100)
                    )
                    scale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }
            }
            onClick()
        },
        modifier = modifier.size(48.dp)
    ) {
        Icon(
            imageVector = if (isFavorite) MScanIcons.StarFilled else MScanIcons.StarOutline,
            contentDescription = if (isFavorite) "Remove from starred" else "Add to starred",
            tint = if (isFavorite) lib.acc else lib.sub,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
        )
    }
}
