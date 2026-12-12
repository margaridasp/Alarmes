package com.example.alarmes

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val prefs = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)
        val entries = runCatching { JSONArray(prefs.getString("entries", "[]")) }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        var changed = false

        for (index in 0 until entries.length()) {
            val entry = runCatching { entries.getJSONObject(index) }.getOrNull() ?: continue
            if (!entry.optBoolean("enabled", true)) continue

            val dateMillis = entry.optLong("date", -1L)
            val days = entry.optString("days")
                .split(",")
                .mapNotNull(String::toIntOrNull)
                .toSet()
            if (days.isEmpty() && dateMillis > 0 && dateMillis <= now) {
                entry.put("enabled", false)
                changed = true
                continue
            }

            val hour = entry.optInt("hour", 8)
            val minute = entry.optInt("minute", 0)
            val triggerAt = if (days.isNotEmpty()) {
                nextWeeklyTime(hour, minute, days, now) ?: continue
            } else {
                dateMillis.takeIf { it > now } ?: continue
            }
            schedule(context, entry, days, triggerAt, hour, minute)
        }

        if (changed) prefs.edit().putString("entries", entries.toString()).apply()
    }

    private fun nextWeeklyTime(hour: Int, minute: Int, days: Set<Int>, now: Long): Long? {
        return (0..7).asSequence()
            .map { offset ->
                Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, offset)
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }
            .firstOrNull {
                ((it.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1) in days && it.timeInMillis > now
            }
            ?.timeInMillis
    }

    private fun schedule(
        context: Context,
        entry: JSONObject,
        days: Set<Int>,
        triggerAt: Long,
        hour: Int,
        minute: Int
    ) {
        val id = entry.optInt("id")
        val alarmIntent = Intent(context, AlarmReceiver::class.java)
            .putExtra("id", id)
            .putExtra("label", entry.optString("label"))
            .putExtra("description", entry.optString("description"))
            .putExtra("hour", hour)
            .putExtra("minute", minute)
            .putExtra("weekly", days.isNotEmpty())
            .putExtra("days", days.sorted().joinToString(","))
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            id,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (android.os.Build.VERSION.SDK_INT >= 31 && manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
    }
}
