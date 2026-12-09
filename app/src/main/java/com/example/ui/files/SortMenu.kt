package com.example.ui.files

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.core.database.DocumentEntity
import com.example.ui.components.MScanIcons
import com.example.ui.theme.LibraryType
import com.example.ui.theme.LocalLibraryColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Persisted sort options for My Library matching the HTML popover specification.
 */
enum class LibrarySortOption(val label: String) {
    DATE_DESC("Newest first"),
    DATE_ASC("Oldest first"),
    NAME_ASC("Name (A to Z)"),
    SIZE_DESC("Largest first");

    companion object {
        fun fromStored(value: String?): LibrarySortOption =
            entries.firstOrNull { it.name == value } ?: DATE_DESC

        fun sortDocuments(
            docs: List<DocumentEntity>,
            option: LibrarySortOption
        ): List<DocumentEntity> = when (option) {
            DATE_DESC -> docs.sortedByDescending { it.updatedAt }
            DATE_ASC -> docs.sortedBy { it.updatedAt }
            NAME_ASC -> docs.sortedBy { it.name.lowercase() }
            SIZE_DESC -> docs.sortedByDescending { it.fileSizeBytes }
        }
    }
}

private val PopoverEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Custom animated Sort & Quick Actions popover anchored to the sort icon button:
 * - Scales from 0.6 to 1.0 from top-right (sort icon origin)
 * - Rows stagger in 35ms apart
 * - Active sort row shows orange tint (--accT) + animated drawing checkmark
 * - Respects system remove-animations setting (LocalReducedMotion)
 */
@Composable
fun LibrarySortPopover(
    currentSort: LibrarySortOption,
    onSelectSort: (LibrarySortOption) -> Unit,
    onSelectItems: () -> Unit,
    onImportPhotos: () -> Unit,
    onDismiss: () -> Unit
) {
    val lib = LocalLibraryColors.current
    val reducedMotion = LocalReducedMotion.current

    val popScale = remember { Animatable(if (reducedMotion) 1f else 0.6f) }
    val popAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            launch {
                popAlpha.animateTo(1f, tween(durationMillis = 160, easing = PopoverEaseOut))
            }
            launch {
                popScale.animateTo(1f, tween(durationMillis = 240, easing = PopoverEaseOut))
            }
        }
    }

    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(x = 0, y = 136),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 236.dp, max = 268.dp)
                .graphicsLayer {
                    scaleX = popScale.value
                    scaleY = popScale.value
                    alpha = popAlpha.value
                    transformOrigin = TransformOrigin(0.92f, 0f)
                }
                .shadow(
                    elevation = 20.dp,
                    shape = MScanRadii.LibraryCardShape,
                    ambientColor = Color.Black.copy(alpha = 0.16f),
                    spotColor = Color.Black.copy(alpha = 0.18f)
                )
                .clip(MScanRadii.LibraryCardShape)
                .background(lib.pop)
                .border(1.dp, lib.line, MScanRadii.LibraryCardShape)
                .testTag("library_sort_popover")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 8.dp)
            ) {
                Text(
                    text = "SORT BY",
                    style = LibraryType.menuTitle,
                    color = lib.sub,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )

                LibrarySortOption.entries.forEachIndexed { index, option ->
                    val isSelected = option == currentSort
                    StaggeredMenuRow(
                        staggerIndex = index,
                        reducedMotion = reducedMotion
                    ) {
                        SortOptionRow(
                            label = option.label,
                            selected = isSelected,
                            reducedMotion = reducedMotion,
                            onClick = { onSelectSort(option) },
                            modifier = Modifier.testTag("sort_option_${option.name.lowercase()}")
                        )
                    }
                }

                HorizontalDivider(
                    color = lib.line,
                    thickness = 1.dp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )

                StaggeredMenuRow(
                    staggerIndex = LibrarySortOption.entries.size,
                    reducedMotion = reducedMotion
                ) {
                    PopoverActionRow(
                        icon = MScanIcons.CheckCircle,
                        label = "Select items",
                        onClick = onSelectItems,
                        modifier = Modifier.testTag("sort_menu_select_items")
                    )
                }

                StaggeredMenuRow(
                    staggerIndex = LibrarySortOption.entries.size + 1,
                    reducedMotion = reducedMotion
                ) {
                    PopoverActionRow(
                        icon = MScanIcons.Image,
                        label = "Import photos",
                        onClick = onImportPhotos,
                        modifier = Modifier.testTag("sort_menu_import_photos")
                    )
                }
            }
        }
    }
}

@Composable
private fun StaggeredMenuRow(
    staggerIndex: Int,
    reducedMotion: Boolean,
    content: @Composable () -> Unit
) {
    val alphaAnim = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val offsetY = remember { Animatable(if (reducedMotion) 0f else 12f) }

    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay(staggerIndex * 35L)
            launch {
                alphaAnim.animateTo(1f, tween(durationMillis = 170, easing = PopoverEaseOut))
            }
            launch {
                offsetY.animateTo(0f, tween(durationMillis = 200, easing = PopoverEaseOut))
            }
        }
    }

    Box(
        modifier = Modifier.graphicsLayer {
            alpha = alphaAnim.value
            translationY = offsetY.value
        }
    ) {
        content()
    }
}

@Composable
private fun SortOptionRow(
    label: String,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    val rowShape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(rowShape)
            .background(if (selected) lib.accT else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = LibraryType.menuItem.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) lib.accD else lib.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Spacer(Modifier.width(8.dp))
            AnimatedDrawCheckmark(
                color = lib.acc,
                reducedMotion = reducedMotion,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun AnimatedDrawCheckmark(
    color: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay(60L)
            progress.animateTo(1f, tween(durationMillis = 240, easing = PopoverEaseOut))
        }
    }

    Canvas(modifier = modifier) {
        val fullPath = Path().apply {
            moveTo(size.width * 0.16f, size.height * 0.52f)
            lineTo(size.width * 0.42f, size.height * 0.78f)
            lineTo(size.width * 0.86f, size.height * 0.26f)
        }
        val measure = PathMeasure()
        measure.setPath(fullPath, forceClosed = false)
        val partialPath = Path()
        measure.getSegment(0f, measure.length * progress.value, partialPath, startWithMoveTo = true)
        drawPath(
            path = partialPath,
            color = color,
            style = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
private fun PopoverActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = lib.sub,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = LibraryType.menuItem,
            color = lib.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
