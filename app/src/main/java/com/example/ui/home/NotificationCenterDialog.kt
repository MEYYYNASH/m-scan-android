package com.example.ui.home

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.notifications.AppNotificationHelper
import com.example.core.notifications.AppNotificationItem
import com.example.core.notifications.NotificationCategory
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.MScanSpringSwitch
import com.example.ui.components.pressScale
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.tr

/**
 * Designed Glassmorphic Notification Center Sheet / Dialog:
 * - Permission & Status Header Card with 1-tap "Allow Notifications" (POST_NOTIFICATIONS runtime request)
 *   or "Send test alert" when active
 * - Category Filter Pills (All | Scans & PDF | AI & OCR | Updates)
 * - Rich Notification Feed Cards with category icon badges, unread dots, relative timestamps,
 *   and 1-tap navigation to scanned documents or update checks.
 */
@Composable
fun NotificationCenterDialog(
    notifications: List<AppNotificationItem>,
    notificationsEnabledPref: Boolean,
    onSetNotificationsEnabled: (Boolean) -> Unit,
    onMarkRead: (Long) -> Unit,
    onMarkAllRead: () -> Unit,
    onDismissItem: (Long) -> Unit,
    onClearAll: () -> Unit,
    onSendTestAlert: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onOpenUpdateCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalMScanColors.current
    val isKhmer = LocalAppLanguage.current == AppLanguage.KHMER

    var hasSystemPermission by remember {
        mutableStateOf(AppNotificationHelper.hasNotificationPermission(context))
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf(NotificationCategory.ALL) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasSystemPermission = granted || AppNotificationHelper.hasNotificationPermission(context)
        if (hasSystemPermission) {
            onSetNotificationsEnabled(true)
            onSendTestAlert()
        } else {
            permissionDeniedOnce = true
        }
    }

    fun requestOrEnableNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasSystemPermission) {
            if (permissionDeniedOnce) {
                runCatching {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                    context.startActivity(intent)
                }.onFailure {
                    runCatching {
                        val fallback = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        context.startActivity(fallback)
                    }
                }
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            hasSystemPermission = AppNotificationHelper.hasNotificationPermission(context)
            onSetNotificationsEnabled(true)
        }
    }

    val filteredNotifications = remember(notifications, selectedCategory) {
        if (selectedCategory == NotificationCategory.ALL) {
            notifications
        } else {
            notifications.filter { it.category == selectedCategory }
        }
    }
    val unreadCount = remember(notifications) { notifications.count { !it.isRead } }
    val isFullyActive = hasSystemPermission && notificationsEnabledPref

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 16.dp, vertical = 28.dp)
                .testTag("notification_center_dialog"),
            contentAlignment = Alignment.TopCenter
        ) {
            GlassSurface(
                shape = MScanRadii.HeroShape,
                strong = true,
                shadowElevation = 22.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 660.dp)
                    .clickable(enabled = false) {}
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Header bar with bell icon, title, unread badge, Mark all read & Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(ext.actionAccent, ext.selectedTint)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Bell,
                                    contentDescription = null,
                                    tint = ext.onActionAccent,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = tr("Notification Center", "មជ្ឈមណ្ឌលជូនដំណឹង"),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (unreadCount > 0) {
                                        Surface(
                                            shape = MScanRadii.PillShape,
                                            color = ext.actionAccent
                                        ) {
                                            Text(
                                                text = "$unreadCount",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = ext.onActionAccent,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = tr(
                                        "Batch scans, OCR, AI & release alerts",
                                        "ដំណឹងស្កេនឯកសារ OCR, AI និងកំណែថ្មី"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("notification_center_close_btn")
                        ) {
                            Icon(
                                imageVector = MScanIcons.Close,
                                contentDescription = "Close notifications",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // 2. Permission & System Notification Control Card
                    Surface(
                        shape = MScanRadii.CardShape,
                        color = if (isFullyActive) {
                            ext.verifiedGreen.copy(alpha = 0.12f)
                        } else {
                            ext.selectedTint.copy(alpha = 0.55f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = if (isFullyActive) ext.verifiedGreen.copy(alpha = 0.35f) else ext.actionAccent.copy(alpha = 0.45f),
                                shape = MScanRadii.CardShape
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (isFullyActive) ext.verifiedGreen else ext.actionAccent)
                                        )
                                        Text(
                                            text = if (isFullyActive) {
                                                tr("Notifications allowed & active", "បានអនុញ្ញាត និងបើកការជូនដំណឹង")
                                            } else if (!hasSystemPermission) {
                                                tr("Allow app notifications", "អនុញ្ញាតឱ្យកម្មវិធីជូនដំណឹង")
                                            } else {
                                                tr("Notifications paused", "បានផ្អាកការជូនដំណឹង")
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (isFullyActive) {
                                            tr(
                                                "Receive instant alerts when multi-page PDF exports, OCR, or GitHub updates complete.",
                                                "ទទួលដំណឹងភ្លាមៗនៅពេលរក្សាទុក PDF ច្រើនទំព័រ ស្រង់អក្សរ OCR ឬមានកំណែថ្មី។"
                                            )
                                        } else {
                                            tr(
                                                "Grant notification permission so M-Scan can alert you when batch scans, OCR, and updates finish.",
                                                "សូមចុចអនុញ្ញាតការជូនដំណឹង ដើម្បីទទួលដំណឹងពេលស្កេន PDF និងអាប់ដេតរួចរាល់។"
                                            )
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Spacer(Modifier.width(10.dp))
                                MScanSpringSwitch(
                                    checked = isFullyActive,
                                    onCheckedChange = { wantEnabled ->
                                        if (wantEnabled) {
                                            requestOrEnableNotifications()
                                        } else {
                                            onSetNotificationsEnabled(false)
                                        }
                                    },
                                    labelDescription = "Toggle app notifications"
                                )
                            }

                            if (!isFullyActive) {
                                Button(
                                    onClick = { requestOrEnableNotifications() },
                                    shape = MScanRadii.PillShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ext.actionAccent,
                                        contentColor = ext.onActionAccent
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("notification_center_allow_btn")
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.Bell,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (permissionDeniedOnce && !hasSystemPermission) {
                                            tr("Open Notification Settings", "បើកការកំណត់ការជូនដំណឹង")
                                        } else {
                                            tr("Allow Notifications", "អនុញ្ញាតការជូនដំណឹង")
                                        },
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = onSendTestAlert,
                                        shape = MScanRadii.PillShape,
                                        modifier = Modifier
                                            .height(44.dp)
                                            .testTag("notification_center_test_btn")
                                    ) {
                                        Icon(
                                            imageVector = MScanIcons.Sparkle,
                                            contentDescription = null,
                                            tint = ext.actionAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = tr("Send test alert", "សាកល្បងជូនដំណឹង"),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (unreadCount > 0) {
                                            TextButton(
                                                onClick = onMarkAllRead,
                                                modifier = Modifier
                                                    .height(44.dp)
                                                    .testTag("notification_center_mark_all_read_btn")
                                            ) {
                                                Text(
                                                    text = tr("Mark read", "អានទាំងអស់"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = ext.actionAccent
                                                )
                                            }
                                        }
                                        if (notifications.isNotEmpty()) {
                                            TextButton(
                                                onClick = onClearAll,
                                                modifier = Modifier
                                                    .height(44.dp)
                                                    .testTag("notification_center_clear_all_btn")
                                            ) {
                                                Text(
                                                    text = tr("Clear", "សម្អាត"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Category Filter Chips (All | Scans & PDF | AI & OCR | Updates)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(NotificationCategory.entries, key = { it.id }) { cat ->
                            val selected = selectedCategory == cat
                            val countForCat = if (cat == NotificationCategory.ALL) {
                                notifications.size
                            } else {
                                notifications.count { it.category == cat }
                            }
                            Box(
                                modifier = Modifier
                                    .height(38.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (selected) ext.selectedTint else ext.glassEdge)
                                    .border(
                                        1.dp,
                                        if (selected) ext.actionAccent else ext.glassBorder,
                                        MScanRadii.PillShape
                                    )
                                    .pressScale { selectedCategory = cat }
                                    .padding(horizontal = 14.dp)
                                    .testTag("notification_filter_${cat.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = buildString {
                                        append(if (isKhmer) cat.labelKm else cat.labelEn)
                                        if (countForCat > 0) append(" ($countForCat)")
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // 4. Notification Cards List or Empty State
                    if (filteredNotifications.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(ext.selectedTint),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.CheckCircle,
                                        contentDescription = null,
                                        tint = ext.onSelectedTint,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Text(
                                    text = tr("All caught up!", "មិនមានការជូនដំណឹងថ្មីទេ!"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr(
                                        "New batch scan exports, OCR completions, and release updates will appear here.",
                                        "រាល់ដំណឹងស្កេន PDF ការស្រង់អក្សរ OCR និងកំណែអាប់ដេតថ្មីនឹងបង្ហាញនៅទីនេះ។"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 8.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            items(filteredNotifications, key = { it.id }) { item ->
                                NotificationCardRow(
                                    item = item,
                                    isKhmer = isKhmer,
                                    onClick = {
                                        onMarkRead(item.id)
                                        when {
                                            item.documentId != null -> {
                                                onDismiss()
                                                onOpenDocument(item.documentId)
                                            }
                                            item.isUpdateAlert -> {
                                                onDismiss()
                                                onOpenUpdateCheck()
                                            }
                                        }
                                    },
                                    onDismissItem = { onDismissItem(item.id) }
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
private fun NotificationCardRow(
    item: AppNotificationItem,
    isKhmer: Boolean,
    onClick: () -> Unit,
    onDismissItem: () -> Unit
) {
    val ext = LocalMScanColors.current
    val badgeColor = when (item.category) {
        NotificationCategory.SCANS -> ext.actionAccent
        NotificationCategory.AI_OCR -> Color(0xFF10A37F)
        NotificationCategory.UPDATES -> Color(0xFF3B82F6)
        NotificationCategory.ALL -> ext.actionAccent
    }
    val badgeIcon = when (item.category) {
        NotificationCategory.SCANS -> MScanIcons.Scan
        NotificationCategory.AI_OCR -> MScanIcons.Sparkle
        NotificationCategory.UPDATES -> MScanIcons.Update
        NotificationCategory.ALL -> MScanIcons.Bell
    }

    Surface(
        shape = MScanRadii.CardShape,
        color = if (!item.isRead) ext.selectedTint.copy(alpha = 0.38f) else ext.glassEdge,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (!item.isRead) 1.2.dp else 1.dp,
                color = if (!item.isRead) badgeColor.copy(alpha = 0.45f) else ext.glassBorder,
                shape = MScanRadii.CardShape
            )
            .pressScale(onClick = onClick)
            .testTag("notification_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(badgeColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = badgeIcon,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!item.isRead) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(ext.actionAccent)
                        )
                    }
                    Text(
                        text = if (isKhmer) item.titleKm else item.titleEn,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (!item.isRead) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = AppNotificationHelper.formatRelativeTime(item.timestampMs, isKhmer),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isKhmer) item.bodyKm else item.bodyEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.documentId != null || item.isUpdateAlert) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (item.documentId != null) {
                            if (isKhmer) "ចុចដើម្បីបើកឯកសារ →" else "Tap to open document →"
                        } else {
                            if (isKhmer) "ចុចដើម្បីមើលកំណែថ្មី →" else "Tap to view update →"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = badgeColor
                    )
                }
            }

            IconButton(
                onClick = onDismissItem,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = MScanIcons.Close,
                    contentDescription = "Dismiss notification",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
