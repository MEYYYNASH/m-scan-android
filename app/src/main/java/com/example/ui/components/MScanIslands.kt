package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.TopIslandKind
import com.example.ui.TopIslandState
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.delay

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

/**
 * Zero-footprint transient status toast (replaces the permanent top dynamic island).
 * Appears smoothly above the bottom dock ONLY while an active status event is running
 * (OCR, export, saved, checking updates, or error), then vanishes completely.
 */
@Composable
fun MScanStatusToast(
    state: TopIslandState,
    onResetIdle: () -> Unit,
    bottomBarVisible: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    val isActive = state.kind != TopIslandKind.IDLE

    LaunchedEffect(state.eventId, state.kind) {
        if (state.kind != TopIslandKind.IDLE) {
            val isSpinner = state.kind == TopIslandKind.CHECKING_UPDATES || state.kind == TopIslandKind.OCR_RUNNING
            if (!isSpinner) {
                delay(MScanMotion.IslandAutoCollapseMs)
                onResetIdle()
            }
        }
    }

    AnimatedVisibility(
        visible = isActive,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = 20.dp,
                end = 20.dp,
                bottom = if (bottomBarVisible) 92.dp else 20.dp
            ),
        enter = if (reducedMotion) fadeIn(tween(80)) else slideInVertically(
            animationSpec = tween(220, easing = EmphasizedDecelerate),
            initialOffsetY = { it / 2 }
        ) + fadeIn(tween(180)),
        exit = if (reducedMotion) fadeOut(tween(80)) else slideOutVertically(
            animationSpec = tween(150),
            targetOffsetY = { it / 2 }
        ) + fadeOut(tween(130))
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter
        ) {
            GlassSurface(
                shape = MScanRadii.PillShape,
                strong = true,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .clickable { onResetIdle() }
                    .testTag("mscan_status_toast")
            ) {
                Row(
                    modifier = Modifier
                        .height(42.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (state.kind) {
                        TopIslandKind.CHECKING_UPDATES, TopIslandKind.OCR_RUNNING -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 1.8.dp,
                                color = ext.actionAccent
                            )
                        }
                        TopIslandKind.UP_TO_DATE, TopIslandKind.EXPORTED, TopIslandKind.SAVED -> {
                            Icon(
                                imageVector = MScanIcons.CheckCircle,
                                contentDescription = "Success",
                                tint = ext.verifiedGreen,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        TopIslandKind.ERROR -> {
                            Icon(
                                imageVector = MScanIcons.AlertCircle,
                                contentDescription = "Error",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        TopIslandKind.IDLE -> Unit
                    }
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

enum class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val order: Int
) {
    HOME("home", "Home", MScanIcons.Home, 0),
    SEARCH("search", "Search", MScanIcons.Search, 1),
    SCAN("scanner", "Scan", MScanIcons.Plus, 2),
    FILES("files", "Library", MScanIcons.Library, 3),
    PROFILE("profile", "Profile", MScanIcons.Profile, 4)
}

/**
 * Refined floating pill dock navigation:
 * - Pure pill dock with crisp surface contrast (no shape snapping)
 * - Active tab smoothly glides into a tinted pill with label; inactive tabs show icons only
 * - Center action button rotates 135° and opens a detached scrim-backed quick action sheet above the dock
 * - Slides cleanly down when a detail screen opens
 */
@Composable
fun MScanBottomIsland(
    visible: Boolean,
    currentRoute: String?,
    onTabSelected: (BottomNavTab) -> Unit,
    onActionScan: () -> Unit,
    onActionImportPdf: () -> Unit,
    onActionImportImage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    var scanMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(visible, currentRoute) {
        if (!visible) scanMenuExpanded = false
    }

    val plusRotation by animateFloatAsState(
        targetValue = if (scanMenuExpanded) 135f else 0f,
        animationSpec = if (reducedMotion) tween(0) else MScanMotion.islandSpring(),
        label = "scan_button_rotation"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle scrim when quick-action tray is expanded so underlying cards step back cleanly
        AnimatedVisibility(
            visible = visible && scanMenuExpanded,
            enter = fadeIn(tween(if (reducedMotion) 0 else 180)),
            exit = fadeOut(tween(if (reducedMotion) 0 else 140)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (ext.isDark) 0.48f else 0.24f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { scanMenuExpanded = false }
            )
        }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = if (reducedMotion) fadeIn(tween(80)) else slideInVertically(
                animationSpec = tween(240, easing = EmphasizedDecelerate),
                initialOffsetY = { it + 32 }
            ) + fadeIn(tween(180)),
            exit = if (reducedMotion) fadeOut(tween(80)) else slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it + 32 }
            ) + fadeOut(tween(140))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Detached floating quick-action sheet above the pill dock
                AnimatedVisibility(
                    visible = scanMenuExpanded,
                    enter = if (reducedMotion) fadeIn(tween(80)) else slideInVertically(
                        animationSpec = tween(220, easing = EmphasizedDecelerate),
                        initialOffsetY = { it / 2 }
                    ) + scaleIn(
                        animationSpec = tween(220, easing = EmphasizedDecelerate),
                        initialScale = 0.94f,
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    ) + fadeIn(tween(160)),
                    exit = if (reducedMotion) fadeOut(tween(80)) else slideOutVertically(
                        animationSpec = tween(150),
                        targetOffsetY = { it / 3 }
                    ) + scaleOut(
                        animationSpec = tween(150),
                        targetScale = 0.96f,
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    ) + fadeOut(tween(120))
                ) {
                    GlassSurface(
                        shape = MScanRadii.CardShape,
                        strong = true,
                        fillColor = ext.navIslandSurface,
                        borderColor = ext.navIslandBorder,
                        shadowElevation = 20.dp,
                        modifier = Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IslandQuickActionPill(
                                icon = MScanIcons.Scan,
                                label = "Scan",
                                highlighted = true,
                                onClick = {
                                    scanMenuExpanded = false
                                    onActionScan()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("island_action_scan")
                            )
                            IslandQuickActionPill(
                                icon = MScanIcons.Pdf,
                                label = "Import PDF",
                                highlighted = false,
                                onClick = {
                                    scanMenuExpanded = false
                                    onActionImportPdf()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("island_action_import_pdf")
                            )
                            IslandQuickActionPill(
                                icon = MScanIcons.Image,
                                label = "Import image",
                                highlighted = false,
                                onClick = {
                                    scanMenuExpanded = false
                                    onActionImportImage()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("island_action_import_image")
                            )
                        }
                    }
                }

                // Pure floating pill navigation dock
                GlassSurface(
                    shape = MScanRadii.PillShape,
                    strong = true,
                    fillColor = ext.navIslandSurface,
                    borderColor = ext.navIslandBorder,
                    shadowElevation = 18.dp,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(66.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        BottomNavTab.entries.forEach { tab ->
                            val isSelected = currentRoute == tab.route
                            if (tab == BottomNavTab.SCAN) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(CircleShape)
                                        .background(ext.actionAccent)
                                        .pressScale { scanMenuExpanded = !scanMenuExpanded }
                                        .semantics {
                                            contentDescription = if (scanMenuExpanded) "Close scan actions" else "Scan and import actions"
                                        }
                                        .testTag("nav_tab_scan"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.Plus,
                                        contentDescription = null,
                                        tint = ext.onActionAccent,
                                        modifier = Modifier
                                            .size(23.dp)
                                            .rotate(plusRotation)
                                    )
                                }
                            } else {
                                val tabBg by animateColorAsState(
                                    targetValue = if (isSelected) ext.selectedTint else Color.Transparent,
                                    animationSpec = tween(if (reducedMotion) 0 else 200),
                                    label = "tab_bg_${tab.route}"
                                )
                                val tabFg by animateColorAsState(
                                    targetValue = if (isSelected) ext.onSelectedTint else ext.navInactiveIcon,
                                    animationSpec = tween(if (reducedMotion) 0 else 200),
                                    label = "tab_fg_${tab.route}"
                                )
                                val iconScale by animateFloatAsState(
                                    targetValue = if (isSelected && !reducedMotion) 1.08f else 1f,
                                    animationSpec = MScanMotion.popSpring(),
                                    label = "tab_icon_scale_${tab.route}"
                                )

                                Row(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .widthIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .background(tabBg)
                                        .pressScale {
                                            scanMenuExpanded = false
                                            onTabSelected(tab)
                                        }
                                        .padding(horizontal = if (isSelected) 14.dp else 12.dp)
                                        .semantics { contentDescription = tab.label }
                                        .testTag("nav_tab_${tab.route}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = null,
                                        tint = tabFg,
                                        modifier = Modifier
                                            .size(21.dp)
                                            .graphicsLayer {
                                                scaleX = iconScale
                                                scaleY = iconScale
                                            }
                                    )
                                    AnimatedVisibility(
                                        visible = isSelected,
                                        enter = if (reducedMotion) fadeIn(tween(60)) else expandHorizontally(
                                            animationSpec = MScanMotion.islandSpring(),
                                            expandFrom = Alignment.Start
                                        ) + fadeIn(tween(180)),
                                        exit = if (reducedMotion) fadeOut(tween(60)) else shrinkHorizontally(
                                            animationSpec = tween(160),
                                            shrinkTowards = Alignment.Start
                                        ) + fadeOut(tween(100))
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = tab.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = tabFg,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IslandQuickActionPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val bg = if (highlighted) {
        ext.actionAccent
    } else if (ext.isDark) {
        Color(0xFF262B31)
    } else {
        Color(0xFFF3F2EC)
    }
    val fg = if (highlighted) ext.onActionAccent else MaterialTheme.colorScheme.onSurface

    Column(
        modifier = modifier
            .clip(MScanRadii.SmallShape)
            .background(bg)
            .pressScale(onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
