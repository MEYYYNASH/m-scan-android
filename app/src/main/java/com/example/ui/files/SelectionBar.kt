package com.example.ui.files

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.MScanIcons
import com.example.ui.theme.LibraryType
import com.example.ui.theme.LocalLibraryColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii

private val BarEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Dark floating selection action bar that slides up from the bottom when select mode is active
 * (while the floating bottom nav slides down).
 * Displays selected count, Cancel, Delete, plus optional Merge PDF and Move actions.
 */
@Composable
fun LibrarySelectionBar(
    visible: Boolean,
    selectedCount: Int,
    canMergePdf: Boolean,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onMergePdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    val reducedMotion = LocalReducedMotion.current

    AnimatedVisibility(
        visible = visible,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        enter = if (reducedMotion) fadeIn(tween(80)) else (
            slideInVertically(
                animationSpec = tween(280, easing = BarEaseOut),
                initialOffsetY = { (it * 1.4f).toInt() }
            ) + fadeIn(tween(200))
            ),
        exit = if (reducedMotion) fadeOut(tween(80)) else (
            slideOutVertically(
                animationSpec = tween(220, easing = BarEaseOut),
                targetOffsetY = { (it * 1.4f).toInt() }
            ) + fadeOut(tween(150))
            )
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .shadow(
                        elevation = 20.dp,
                        shape = MScanRadii.PillShape,
                        ambientColor = Color.Black.copy(alpha = 0.30f),
                        spotColor = Color.Black.copy(alpha = 0.35f)
                    )
                    .clip(MScanRadii.PillShape)
                    .background(Color(0xFF14171F))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), MScanRadii.PillShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("library_selection_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(lib.acc),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$selectedCount",
                            style = LibraryType.tag.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                    Text(
                        text = if (selectedCount == 1) "selected" else "selected",
                        style = LibraryType.menuItem.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (canMergePdf) {
                        IconButton(
                            onClick = onMergePdf,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("selection_merge_button")
                        ) {
                            Icon(
                                imageVector = MScanIcons.Merge,
                                contentDescription = "Merge selected PDFs",
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    if (selectedCount > 0) {
                        IconButton(
                            onClick = onMove,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("selection_move_button")
                        ) {
                            Icon(
                                imageVector = MScanIcons.Library,
                                contentDescription = "Move selected items",
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(MScanRadii.PillShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = onCancel)
                            .padding(horizontal = 14.dp)
                            .testTag("selection_cancel_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            style = LibraryType.menuItem.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }

                    val deleteEnabled = selectedCount > 0
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(MScanRadii.PillShape)
                            .background(if (deleteEnabled) Color(0xFFEF4444) else Color.White.copy(alpha = 0.08f))
                            .clickable(enabled = deleteEnabled, onClick = onDelete)
                            .padding(horizontal = 14.dp)
                            .testTag("selection_delete_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = MScanIcons.Trash,
                                contentDescription = null,
                                tint = if (deleteEnabled) Color.White else Color.White.copy(alpha = 0.35f),
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Delete",
                                style = LibraryType.menuItem.copy(fontWeight = FontWeight.SemiBold),
                                color = if (deleteEnabled) Color.White else Color.White.copy(alpha = 0.35f)
                            )
                        }
                    }
                }
            }
        }
    }
}
