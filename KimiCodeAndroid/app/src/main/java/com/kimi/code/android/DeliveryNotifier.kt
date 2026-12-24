package com.kimi.code.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.io.File
import java.util.Locale

object DeliveryNotifier {
    const val CHANNEL_ID = "kimi_file_delivery"
    const val EXTRA_DELIVER_PATH = "kimi_deliver_path"
    private const val TAG = "DeliveryNotifier"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val ch = NotificationChannel(CHANNEL_ID, "KimiCoder 文件交付通知", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Agent 完成任务产出文件时主动推送的交付通知，点击可直接打开文件"
                    enableVibration(true)
                }
                nm.createNotificationChannel(ch)
            } catch (e: Throwable) {
                Log.w(TAG, "ensureChannel failed: ${e.message}")
            }
        }
    }

    private fun fmtSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0)
            bytes >= 1024L -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    fun notifyDelivered(context: Context, paths: List<String>, titleHint: String? = null) {
        val valid = paths.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (valid.isEmpty()) return
        ensureChannel(context)
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val first = valid.first()
            val firstFile = File(first)
            val title: String
            val body: String
            if (valid.size == 1) {
                title = if (!titleHint.isNullOrBlank()) titleHint else "已交付：${firstFile.name}"
                body = "${firstFile.name}（${fmtSize(firstFile.length())}）已生成并交付，点击即可打开查看。"
            } else {
                val names = valid.map { File(it).name }
                val previewNames = names.take(3).joinToString("、") + if (names.size > 3) " 等" else ""
                title = if (!titleHint.isNullOrBlank()) titleHint else "KimiCoder 交付了 ${valid.size} 个文件"
                body = "$previewNames 已生成并交付，点击查看文件。"
            }
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "com.kimi.code.android.OPEN_DELIVERY"
                putExtra(EXTRA_DELIVER_PATH, first)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val pi = PendingIntent.getActivity(
                context,
                (System.currentTimeMillis() % 2000000000).toInt(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notif = Notification.Builder(context, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) CHANNEL_ID else KimiServerService.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_SOUND)
                .build()
            nm.notify((System.currentTimeMillis() % 2000000000).toInt(), notif)
            Log.i(TAG, "Notified delivery: $title -> $first")
        } catch (e: Throwable) {
            Log.w(TAG, "notifyDelivered failed: ${e.message}")
        }
    }
}
