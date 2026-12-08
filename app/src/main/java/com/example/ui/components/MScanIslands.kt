package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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

/**
 * Floating top glass status island:
 * - Compact pill labeled "M-Scan" when collapsed
 * - Expands with spring for live status (checking updates, up to date, OCR running, exported, error)
 * - Auto-collapses after ~3 seconds and toggles on tap
 */
@Composable
fun MScanTopIsland(
    state: TopIslandState,
    isOnline: Boolean,
    onResetIdle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(state.eventId, state.kind) {
        if (state.kind != TopIslandKind.IDLE) {
            expanded = true
            val isSpinner = state.kind == TopIslandKind.CHECKING_UPDATES || state.kind == TopIslandKind.OCR_RUNNING
            if (!isSpinner) {
                delay(MScanMotion.IslandAutoCollapseMs)
                expanded = false
                onResetIdle()
            }
        }
    }

    val isStatusActive = state.kind != TopIslandKind.IDLE
    val showExpandedContent = expanded && (isStatusActive || !isOnline)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 8.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        GlassSurface(
            shape = MScanRadii.PillShape,
            strong = showExpandedContent,
            shadowElevation = if (showExpandedContent) 12.dp else 6.dp,
            modifier = Modifier
                .animateContentSize(
                    animationSpec = if (reducedMotion) tween(0) else MScanMotion.islandSpring()
                )
                .clickable(
                    role = Role.Button,
                    onClick = { expanded = !expanded }
                )
                .testTag("mscan_top_island")
        ) {
            Row(
                modifier = Modifier
                    .height(if (showExpandedContent) 42.dp else 36.dp)
                    .padding(horizontal = if (showExpandedContent) 16.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Brand or status leading indicator
                when {
                    state.kind == TopIslandKind.CHECKING_UPDATES || state.kind == TopIslandKind.OCR_RUNNING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 1.8.dp,
                            color = ext.actionAccent
                        )
                    }
                    state.kind == TopIslandKind.UP_TO_DATE || state.kind == TopIslandKind.EXPORTED || state.kind == TopIslandKind.SAVED -> {
                        Icon(
                            imageVector = MScanIcons.CheckCircle,
                            contentDescription = "Success",
                            tint = ext.verifiedGreen,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    state.kind == TopIslandKind.ERROR -> {
                        Icon(
                            imageVector = MScanIcons.AlertCircle,
                            contentDescription = "Error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    !isOnline -> {
                        Icon(
                            imageVector = MScanIcons.WifiOff,
                            contentDescription = "Offline",
                            tint = ext.warningAmber,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(ext.actionAccent)
                        )
                    }
                }

                AnimatedContent(
                    targetState = when {
                        showExpandedContent && isStatusActive -> state.message
                        showExpandedContent && !isOnline -> "Offline mode"
                        expanded -> "M-Scan v1.1.0 • Ready"
                        else -> "M-Scan"
                    },
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "top_island_text"
                ) { label ->
                    Text(
                        text = label,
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
 * Floating glass pill bottom island navigation:
 * - Active tab widens to show its label on lime pill; inactive tabs show icons only
 * - Center scan button rotates 135 degrees and expands the island upward into Scan, Import PDF, Import image
 * - Slides down and away when a detail screen opens and springs back when returning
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

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reducedMotion) fadeIn(tween(100)) else slideInVertically(
            animationSpec = MScanMotion.islandSpring(),
            initialOffsetY = { it + 48 }
        ) + fadeIn(tween(220)),
        exit = if (reducedMotion) fadeOut(tween(100)) else slideOutVertically(
            animationSpec = tween(280),
            targetOffsetY = { it + 48 }
        ) + fadeOut(tween(200))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            GlassSurface(
                shape = if (scanMenuExpanded) MScanRadii.CardShape else MScanRadii.PillShape,
                strong = true,
                fillColor = ext.navIslandSurface,
                borderColor = ext.navIslandBorder,
                shadowElevation = 16.dp,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = if (reducedMotion) tween(0) else MScanMotion.islandSpring()
                    )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Upward expandable action tray (Scan, Import PDF, Import image)
                    AnimatedVisibility(
                        visible = scanMenuExpanded,
                        enter = expandVertically(
                            animationSpec = if (reducedMotion) tween(0) else MScanMotion.islandSpring(),
                            expandFrom = Alignment.Bottom
                        ) + fadeIn(tween(180)),
                        exit = shrinkVertically(
                            animationSpec = if (reducedMotion) tween(0) else tween(200),
                            shrinkTowards = Alignment.Bottom
                        ) + fadeOut(tween(140))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            HorizontalDivider(
                                color = ext.glassBorder,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }

                    // Primary 5-slot floating island bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(68.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        BottomNavTab.entries.forEach { tab ->
                            val isSelected = currentRoute == tab.route
                            if (tab == BottomNavTab.SCAN) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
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
                                            .size(24.dp)
                                            .rotate(plusRotation)
                                    )
                                }
                            } else {
                                val tabBg = if (isSelected) ext.selectedTint else Color.Transparent
                                val tabFg = if (isSelected) ext.onSelectedTint else ext.navInactiveIcon

                                Row(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .widthIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .background(tabBg)
                                        .animateContentSize(
                                            animationSpec = if (reducedMotion) tween(0) else MScanMotion.islandSpring()
                                        )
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
                                        modifier = Modifier.size(22.dp)
                                    )
                                    if (isSelected) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = tabFg,
                                            maxLines = 1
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

@Composable
private fun IslandQuickActionPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val bg = if (highlighted) ext.actionAccent else ext.selectedTint.copy(alpha = if (ext.isDark) 0.2f else 0.65f)
    val fg = if (highlighted) ext.onActionAccent else MaterialTheme.colorScheme.onSurface

    Column(
        modifier = modifier
            .clip(MScanRadii.SmallShape)
            .background(bg)
            .pressScale(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
