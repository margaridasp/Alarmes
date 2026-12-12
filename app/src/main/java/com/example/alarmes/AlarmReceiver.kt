package com.example.alarmes

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import java.util.Calendar

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val label = intent.getStringExtra("label").orEmpty().ifBlank { "Está na hora" }
        val description = intent.getStringExtra("description").orEmpty()
        val hour = intent.getIntExtra("hour", 8)
        val minute = intent.getIntExtra("minute", 0)
        val weekly = intent.getBooleanExtra("weekly", false)
        val notificationIntent = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label)
            .setContentText(description.ifBlank { "Alarme · %02d:%02d".format(hour, minute) })
            .setSubText("Alarme · %02d:%02d".format(hour, minute))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(notificationIntent)
            .build()
        if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            context.getSystemService(NotificationManager::class.java).notify(id, notification)
        }

        if (weekly) {
            val days = intent.getStringExtra("days").orEmpty().split(",").mapNotNull(String::toIntOrNull).toSet()
            val next = (0..7).map { offset ->
                (Calendar.getInstance().clone() as Calendar).apply {
                    add(Calendar.DAY_OF_YEAR, offset)
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }.firstOrNull {
                ((it.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1) in days && it.timeInMillis > System.currentTimeMillis()
            } ?: return
            val alarmIntent = Intent(context, AlarmReceiver::class.java)
                .putExtra("id", id).putExtra("label", label).putExtra("description", description)
                .putExtra("hour", hour).putExtra("minute", minute)
                .putExtra("weekly", true).putExtra("days", days.joinToString(","))
            val pending = PendingIntent.getBroadcast(
                context, id, alarmIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (Build.VERSION.SDK_INT >= 31 && manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "scheduled_alarms"
    }
}
