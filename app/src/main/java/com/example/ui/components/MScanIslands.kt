package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.TopIslandKind
import com.example.ui.TopIslandState
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.tr
import kotlinx.coroutines.delay

private val IslandEaseOut = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1.0f)

/**
 * Zero-footprint transient status toast (NO permanent top dynamic island).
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
                start = 18.dp,
                end = 18.dp,
                bottom = if (bottomBarVisible) 98.dp else 22.dp
            ),
        enter = if (reducedMotion) fadeIn(tween(80)) else slideInVertically(
            animationSpec = tween(MScanMotion.SaveItemDurationMs, easing = IslandEaseOut),
            initialOffsetY = { it / 2 }
        ) + fadeIn(tween(MScanMotion.SaveItemDurationMs)),
        exit = if (reducedMotion) fadeOut(tween(80)) else slideOutVertically(
            animationSpec = tween(180),
            targetOffsetY = { it / 2 }
        ) + fadeOut(tween(150))
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter
        ) {
            GlassSurface(
                shape = MScanRadii.PillShape,
                strong = true,
                shadowElevation = 14.dp,
                modifier = Modifier
                    .clickable { onResetIdle() }
                    .testTag("mscan_status_toast")
            ) {
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (state.kind) {
                        TopIslandKind.CHECKING_UPDATES, TopIslandKind.OCR_RUNNING -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 1.8.dp,
                                color = ext.actionAccent
                            )
                        }
                        TopIslandKind.UP_TO_DATE, TopIslandKind.EXPORTED, TopIslandKind.SAVED -> {
                            Icon(
                                imageVector = MScanIcons.CheckCircle,
                                contentDescription = "Success",
                                tint = ext.verifiedGreen,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        TopIslandKind.ERROR -> {
                            Icon(
                                imageVector = MScanIcons.AlertCircle,
                                contentDescription = "Error",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        TopIslandKind.IDLE -> Unit
                    }
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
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
    val labelKm: String,
    val icon: ImageVector,
    val order: Int
) {
    HOME("home", "Home", "ទំព័រដើម", MScanIcons.Home, 0),
    SEARCH("search", "Search", "ស្វែងរក", MScanIcons.Search, 1),
    SCAN("scanner", "Scan", "ស្កេន", MScanIcons.Plus, 2),
    FILES("files", "Library", "បណ្ណាល័យ", MScanIcons.Library, 3),
    PROFILE("profile", "Profile", "ការកំណត់", MScanIcons.Profile, 4)
}

/**
 * Unified floating glass bottom island matching the HTML .island specification:
 * - Single translucent glass container (36dp radius) that grows upward smoothly into
 *   three rounded glass action tiles (Scan, Import PDF, Import image) when + is tapped
 * - Center 56dp orange FAB rotates 135° with spring overshoot and warm glow
 * - Active tab widens smoothly (52dp -> 110dp) in luminous glass2 pill with crisp label;
 *   inactive tabs remain clean 52dp icon circles
 * - Whole island slides smoothly down and away when any detail page opens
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
        animationSpec = if (reducedMotion) tween(0) else MScanMotion.popSpring(),
        label = "scan_button_rotation"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // Soft tap-to-dismiss scrim when quick-action tray is expanded
        AnimatedVisibility(
            visible = visible && scanMenuExpanded,
            enter = fadeIn(tween(if (reducedMotion) 0 else 200)),
            exit = fadeOut(tween(if (reducedMotion) 0 else 150)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (ext.isDark) 0.40f else 0.16f))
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
                animationSpec = tween(360, easing = IslandEaseOut),
                initialOffsetY = { (it * 1.35f).toInt() }
            ) + fadeIn(tween(220)),
            exit = if (reducedMotion) fadeOut(tween(80)) else slideOutVertically(
                animationSpec = tween(260, easing = IslandEaseOut),
                targetOffsetY = { (it * 1.35f).toInt() }
            ) + fadeOut(tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                // Single unified expandable glass container (.island.glass)
                GlassSurface(
                    shape = MScanRadii.IslandShape,
                    strong = false,
                    fillColor = ext.navIslandSurface,
                    borderColor = ext.navIslandBorder,
                    shadowElevation = 20.dp,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Upward-expanding action menu inside the same glass island (.menu)
                        AnimatedVisibility(
                            visible = scanMenuExpanded,
                            enter = if (reducedMotion) fadeIn(tween(80)) else expandVertically(
                                animationSpec = MScanMotion.islandSpring(),
                                expandFrom = Alignment.Bottom
                            ) + fadeIn(tween(220, delayMillis = 50)),
                            exit = if (reducedMotion) fadeOut(tween(80)) else shrinkVertically(
                                animationSpec = tween(200, easing = IslandEaseOut),
                                shrinkTowards = Alignment.Bottom
                            ) + fadeOut(tween(130))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IslandQuickActionTile(
                                    icon = MScanIcons.Scan,
                                    label = tr("Scan", "ស្កេនកាមេរ៉ា"),
                                    onClick = {
                                        scanMenuExpanded = false
                                        onActionScan()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("island_action_scan")
                                )
                                IslandQuickActionTile(
                                    icon = MScanIcons.Pdf,
                                    label = tr("Import PDF", "បញ្ចូល PDF"),
                                    onClick = {
                                        scanMenuExpanded = false
                                        onActionImportPdf()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("island_action_import_pdf")
                                )
                                IslandQuickActionTile(
                                    icon = MScanIcons.Image,
                                    label = tr("Import image", "បញ្ចូលរូបភាព"),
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

                        // Navigation tab bar (.bar)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            BottomNavTab.entries.forEach { tab ->
                                val isSelected = currentRoute == tab.route
                                if (tab == BottomNavTab.SCAN) {
                                    Box(
                                        modifier = Modifier
                                            .size(58.dp)
                                            .shadow(
                                                elevation = 16.dp,
                                                shape = CircleShape,
                                                ambientColor = ext.actionAccent.copy(alpha = 0.55f),
                                                spotColor = ext.actionAccent.copy(alpha = 0.55f)
                                            )
                                            .clip(CircleShape)
                                            .background(ext.actionAccent)
                                            .border(2.dp, Color.White.copy(alpha = 0.32f), CircleShape)
                                            .pressScale { scanMenuExpanded = !scanMenuExpanded }
                                            .semantics {
                                                contentDescription = if (scanMenuExpanded) "Close scan actions" else "New scan"
                                            }
                                            .testTag("nav_tab_scan"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = MScanIcons.Plus,
                                            contentDescription = null,
                                            tint = ext.onActionAccent,
                                            modifier = Modifier
                                                .size(27.dp)
                                                .graphicsLayer { rotationZ = plusRotation }
                                        )
                                    }
                                } else {
                                    val tabWidth by animateDpAsState(
                                        targetValue = if (isSelected) 108.dp else 52.dp,
                                        animationSpec = if (reducedMotion) tween(0) else MScanMotion.islandSpring(),
                                        label = "tab_w_${tab.route}"
                                    )
                                    val tabBg by animateColorAsState(
                                        targetValue = if (isSelected) ext.glassSurfaceStrong else Color.Transparent,
                                        animationSpec = tween(if (reducedMotion) 0 else 220),
                                        label = "tab_bg_${tab.route}"
                                    )
                                    val tabFg by animateColorAsState(
                                        targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface else ext.navInactiveIcon,
                                        animationSpec = tween(if (reducedMotion) 0 else 220),
                                        label = "tab_fg_${tab.route}"
                                    )
                                    val labelAlpha by animateFloatAsState(
                                        targetValue = if (isSelected) 1f else 0f,
                                        animationSpec = tween(if (reducedMotion) 0 else 200),
                                        label = "tab_alpha_${tab.route}"
                                    )

                                    Box(
                                        modifier = Modifier
                                            .height(52.dp)
                                            .width(tabWidth)
                                            .then(
                                                if (isSelected) {
                                                    Modifier.shadow(
                                                        elevation = 6.dp,
                                                        shape = CircleShape,
                                                        ambientColor = Color.Black.copy(alpha = 0.12f),
                                                        spotColor = Color.Black.copy(alpha = 0.12f)
                                                    )
                                                } else Modifier
                                            )
                                            .clip(CircleShape)
                                            .background(tabBg)
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(
                                                        1.dp,
                                                        Brush.linearGradient(
                                                            listOf(ext.glassTopHighlight, ext.glassBorder)
                                                        ),
                                                        CircleShape
                                                    )
                                                } else Modifier
                                            )
                                            .pressScale {
                                                scanMenuExpanded = false
                                                onTabSelected(tab)
                                            }
                                            .semantics { contentDescription = tab.label }
                                            .testTag("nav_tab_${tab.route}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        ) {
                                            Icon(
                                                imageVector = tab.icon,
                                                contentDescription = null,
                                                tint = tabFg,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            if (isSelected || labelAlpha > 0.02f) {
                                                val displayTabLabel = if (LocalAppLanguage.current == AppLanguage.KHMER) {
                                                    tab.labelKm
                                                } else {
                                                    tab.label
                                                }
                                                Spacer(Modifier.width(if (isSelected) 7.dp else 0.dp))
                                                Text(
                                                    text = displayTabLabel,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = tabFg.copy(alpha = labelAlpha),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Clip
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
}

@Composable
private fun IslandQuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    GlassSurface(
        shape = RoundedCornerShape(22.dp),
        strong = true,
        shadowElevation = 6.dp,
        modifier = modifier.pressScale(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(8.dp))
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
