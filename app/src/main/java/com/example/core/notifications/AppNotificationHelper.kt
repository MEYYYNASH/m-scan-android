package com.example.core.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

enum class NotificationCategory(
    val id: String,
    val labelEn: String,
    val labelKm: String
) {
    ALL("all", "All", "ទាំងអស់"),
    SCANS("scans", "Scans & PDF", "ស្កេន & PDF"),
    AI_OCR("ai_ocr", "AI & OCR", "AI & OCR"),
    UPDATES("updates", "Updates", "កំណែអាប់ដេត")
}

data class AppNotificationItem(
    val id: Long = System.nanoTime(),
    val titleEn: String,
    val titleKm: String,
    val bodyEn: String,
    val bodyKm: String,
    val category: NotificationCategory,
    val timestampMs: Long = System.currentTimeMillis(),
    val documentId: Long? = null,
    val isUpdateAlert: Boolean = false,
    val isRead: Boolean = false
)

/**
 * Helper for Android 13+ (POST_NOTIFICATIONS) permission checks, NotificationChannel creation,
 * and posting real Android system notifications for M-Scan activity events.
 */
object AppNotificationHelper {
    const val CHANNEL_ID = "mscan_activity_channel"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "M-Scan Activity & Document Alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts when multi-page batch scans, PDF exports, OCR, or app updates finish"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun requiresRuntimePermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    @SuppressLint("MissingPermission")
    fun postSystemNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            ensureChannel(context)
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        }.getOrDefault(false)
    }

    fun formatRelativeTime(timestampMs: Long, isKhmer: Boolean, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = ((nowMs - timestampMs).coerceAtLeast(0L)) / 1000L
        return when {
            diffSec < 60L -> if (isKhmer) "អម្បាញ់មិញ" else "Just now"
            diffSec < 3600L -> {
                val mins = (diffSec / 60L).coerceAtLeast(1L)
                if (isKhmer) "$mins នាទីមុន" else "${mins}m ago"
            }
            diffSec < 86_400L -> {
                val hrs = (diffSec / 3600L).coerceAtLeast(1L)
                if (isKhmer) "$hrs ម៉ោងមុន" else "${hrs}h ago"
            }
            else -> {
                val days = (diffSec / 86_400L).coerceAtLeast(1L)
                if (isKhmer) "$days ថ្ងៃមុន" else "${days}d ago"
            }
        }
    }
}
