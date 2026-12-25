package com.forolderr.wxvideo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews

class WxWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { render(context, appWidgetManager, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        render(context, appWidgetManager, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val editor = prefs(context).edit()
        appWidgetIds.forEach { editor.remove(KEY_PREFIX + it) }
        editor.apply()
    }

    companion object {
        private const val PREFS = "wx_widgets"
        private const val KEY_PREFIX = "w_"
        private const val KEY_PENDING = "pending"

        private fun fitWidgetBitmap(src: Bitmap, widthDp: Int, heightDp: Int): Bitmap {
            val maxPx = 512f
            val scale = minOf(maxPx / widthDp, maxPx / heightDp)
            val w = (widthDp * scale).toInt().coerceAtLeast(1)
            val h = (heightDp * scale).toInt().coerceAtLeast(1)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val radius = 28f * scale
            val clip = Path().apply {
                addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radius, radius, Path.Direction.CW)
            }
            canvas.clipPath(clip)
            val s = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
            val dw = src.width * s
            val dh = src.height * s
            val matrix = Matrix().apply {
                postScale(s, s)
                postTranslate((w - dw) / 2f, (h - dh) / 2f)
            }
            canvas.drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            return out
        }

        private fun widgetSizeDp(manager: AppWidgetManager, widgetId: Int): Pair<Int, Int> {
            val options = manager.getAppWidgetOptions(widgetId)
            val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            return if (w > 0 && h > 0) w to h else 110 to 110
        }

        fun prefs(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun setPendingContact(context: Context, contact: String) {
            prefs(context).edit().putString(KEY_PENDING, contact).apply()
        }

        fun refreshContact(context: Context, contact: String) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WxWidgetProvider::class.java))
            val p = prefs(context)
            ids.forEach { id ->
                if (p.getString(KEY_PREFIX + id, null) == contact) render(context, manager, id)
            }
        }

        fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val stored = prefs(context).getString(KEY_PREFIX + widgetId, null)
            val contact = stored ?: prefs(context).getString(KEY_PENDING, null)
            if (contact == null) return
            if (stored == null) {
                prefs(context).edit()
                    .putString(KEY_PREFIX + widgetId, contact)
                    .remove(KEY_PENDING)
                    .apply()
            }

            val views = RemoteViews(context.packageName, R.layout.widget_contact)
            val avatar = AvatarStore.load(context, contact)
            if (avatar != null) {
                val (wDp, hDp) = widgetSizeDp(manager, widgetId)
                views.setImageViewBitmap(R.id.widget_avatar, fitWidgetBitmap(avatar, wDp, hDp))
                views.setContentDescription(R.id.widget_avatar, contact)
                views.setViewVisibility(R.id.widget_bg_view, View.GONE)
                views.setViewVisibility(R.id.widget_avatar, View.VISIBLE)
                views.setViewVisibility(R.id.widget_name, View.GONE)
                views.setViewVisibility(R.id.widget_badge, View.VISIBLE)
                views.setTextViewText(R.id.widget_badge, contact)
            } else {
                views.setViewVisibility(R.id.widget_bg_view, View.VISIBLE)
                views.setViewVisibility(R.id.widget_avatar, View.GONE)
                views.setViewVisibility(R.id.widget_badge, View.GONE)
                views.setViewVisibility(R.id.widget_name, View.VISIBLE)
                views.setTextViewText(R.id.widget_name, contact)
            }

            val intent = Intent(context, CallFlowActivity::class.java).apply {
                putExtra(ShortcutHelper.EXTRA_CONTACT, contact)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val pending = PendingIntent.getActivity(
                context,
                widgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(widgetId, views)
        }
    }
}
