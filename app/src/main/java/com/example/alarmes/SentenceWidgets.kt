package com.example.alarmes

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews

abstract class SentenceWidgetProvider : AppWidgetProvider() {
    protected abstract val widgetNumber: Int

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateSentenceWidgets(context, widgetNumber, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        updateSentenceWidgets(context, widgetNumber, intArrayOf(appWidgetId))
    }
}

class SentenceWidget1Provider : SentenceWidgetProvider() {
    override val widgetNumber = 1
}

class SentenceWidget2Provider : SentenceWidgetProvider() {
    override val widgetNumber = 2
}

class SentenceWidget3Provider : SentenceWidgetProvider() {
    override val widgetNumber = 3
}

fun updateSentenceWidgets(context: Context, widgetNumber: Int, widgetIds: IntArray? = null) {
    val manager = AppWidgetManager.getInstance(context)
    val provider = when (widgetNumber) {
        1 -> SentenceWidget1Provider::class.java
        2 -> SentenceWidget2Provider::class.java
        else -> SentenceWidget3Provider::class.java
    }
    val ids = widgetIds ?: manager.getAppWidgetIds(ComponentName(context, provider))
    val prefs = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)
    val sentence = prefs.getString("sentence_$widgetNumber", null)
        ?.takeIf(String::isNotBlank) ?: "Add text to this widget"
    val backgroundColor = prefs.getInt("sentence_color_$widgetNumber", DEFAULT_WIDGET_COLOR)
    val selectedSize = prefs.getInt("sentence_size_$widgetNumber", AUTO_TEXT_SIZE)
    ids.forEach { id ->
        val options = manager.getAppWidgetOptions(id)
        val width = maxOf(
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        ).takeIf { it > 0 } ?: 110
        val height = maxOf(
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        ).takeIf { it > 0 } ?: 64
        val textSize = if (selectedSize == AUTO_TEXT_SIZE) {
            autoTextSize(sentence, width, height)
        } else {
            selectedSize
        }
        val views = RemoteViews(context.packageName, R.layout.widget_sentence).apply {
            setTextViewText(R.id.widget_sentence, sentence)
            setTextViewTextSize(
                R.id.widget_sentence,
                android.util.TypedValue.COMPLEX_UNIT_SP,
                textSize.toFloat()
            )
            setInt(R.id.widget_sentence, "setBackgroundColor", backgroundColor)
            setTextColor(R.id.widget_sentence, foregroundFor(backgroundColor))
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                setContentDescription(R.id.widget_sentence, "Widget $widgetNumber: $sentence")
            }
        }
        manager.updateAppWidget(id, views)
    }
}

private const val AUTO_TEXT_SIZE = 0

private fun autoTextSize(text: String, widthDp: Int, heightDp: Int): Int {
    val sizeForLength = when {
        text.length <= 35 -> 20
        text.length <= 75 -> 18
        text.length <= 130 -> 16
        else -> 14
    }
    val widthBonus = when {
        widthDp >= 240 -> 4
        widthDp >= 180 -> 2
        widthDp >= 140 -> 1
        else -> 0
    }
    val heightAdjustment = when {
        heightDp >= 96 -> 2
        heightDp <= 56 -> -2
        else -> 0
    }
    return (sizeForLength + widthBonus + heightAdjustment).coerceIn(14, 26)
}

private const val DEFAULT_WIDGET_COLOR = 0xFFEDEAFF.toInt()

private fun foregroundFor(color: Int): Int {
    val red = android.graphics.Color.red(color)
    val green = android.graphics.Color.green(color)
    val blue = android.graphics.Color.blue(color)
    val luminance = (red * 299 + green * 587 + blue * 114) / 1000
    return if (luminance < 145) android.graphics.Color.WHITE else 0xFF252238.toInt()
}
