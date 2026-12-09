package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Builds the persistent, discreet foreground notification required by Android
 * and Sanad's transparency promise (no embarrassing or revealing wording).
 */
object NotificationHelper {

    const val CHANNEL_ID = "familyblock_status_channel"
    const val NOTIFICATION_ID = 1001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.notification_channel_description)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun buildStatusNotification(
        context: Context,
        blockingActive: Boolean,
        remoteControlLinked: Boolean,
        managerName: String?,
        alwaysOnSystemStart: Boolean = false,
    ): Notification {
        ensureChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (blockingActive) {
            "سَنَد — الحماية نشطة"
        } else {
            "سَنَد — الحماية متوقفة مؤقتاً"
        }

        val statusSegment = if (blockingActive) {
            if (alwaysOnSystemStart) {
                "التصفية الآمنة (DNS 1.1.1.3 / 1.0.0.3 + IPv6) نشطة عبر Always-on VPN."
            } else {
                "اتصال التصفية الآمنة يعمل بالخلفية عبر 1.1.1.3 و 1.0.0.3 + IPv6."
            }
        } else {
            "التصفية متوقفة حالياً، والتطبيق جاهز للتفعيل متى أردت."
        }

        val remoteSegment = if (remoteControlLinked) {
            val who = managerName?.takeIf { it.isNotBlank() } ?: "صديق الرحلة"
            "المتابعة عن بُعد مفعّلة مع ($who)."
        } else {
            "وضع المتابعة عن بُعد جاهز عند الربط بموافقتك."
        }

        val fullText = "$statusSegment $remoteSegment"

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_stat)
            .setContentTitle(title)
            .setContentText(fullText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(fullText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun updateNotification(
        context: Context,
        blockingActive: Boolean,
        remoteControlLinked: Boolean,
        managerName: String?,
        alwaysOnSystemStart: Boolean = false,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.notify(
            NOTIFICATION_ID,
            buildStatusNotification(
                context = context,
                blockingActive = blockingActive,
                remoteControlLinked = remoteControlLinked,
                managerName = managerName,
                alwaysOnSystemStart = alwaysOnSystemStart,
            ),
        )
    }

    const val WAQFA_CHANNEL_ID = "sanad_waqfa_pause_channel"
    const val WAQFA_NOTIFICATION_ID = 1002

    fun notifyWaqfaPauseRequired(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(WAQFA_CHANNEL_ID) == null
        ) {
            val channel = NotificationChannel(
                WAQFA_CHANNEL_ID,
                "تنبيهات وقفة الهادئة",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "إشعار هادئ يدعوك لفتح شاشة التهدئة عند تفعيل وقفة."
            }
            manager.createNotificationChannel(channel)
        }

        val openHelpIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_HELP_NOW, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            WAQFA_NOTIFICATION_ID,
            openHelpIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, WAQFA_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_stat)
            .setContentTitle("سَنَد — وقفة تهدئة")
            .setContentText("اضغط لفتح شاشة «محتاج مساعدة» وإكمال خطوات التهدئة قبل المتابعة.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching { manager.notify(WAQFA_NOTIFICATION_ID, notification) }
    }

    fun clearWaqfaNotification(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(WAQFA_NOTIFICATION_ID) }
    }
}
