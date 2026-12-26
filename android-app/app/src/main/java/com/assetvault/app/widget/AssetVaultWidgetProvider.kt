package com.assetvault.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.assetvault.app.AssetVaultApp
import com.assetvault.app.MainActivity
import com.assetvault.app.R
import com.assetvault.app.data.model.UrgencyLevel

class AssetVaultWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, id)
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AssetVaultWidgetProvider::class.java))
            for (id in ids) {
                updateSingleWidget(context, mgr, id)
            }
        }

        private fun updateSingleWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_asset_vault)
            val intent = Intent(context, MainActivity::class.java)
            val pi = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)

            val app = context.applicationContext as? AssetVaultApp
            val items = app?.repository?.buildUpcomingItems()?.take(3).orEmpty()
            val slotIds = listOf(R.id.widget_item_1, R.id.widget_item_2, R.id.widget_item_3)

            if (items.isEmpty()) {
                views.setTextViewText(R.id.widget_item_1, "✅ ทุกอย่างเรียบร้อย ไม่มีรายการเร่งด่วน")
                views.setTextViewText(R.id.widget_item_2, "แตะเพื่อเพิ่มข้อมูลบ้าน รถ หรือบัตรสำคัญ")
                views.setTextViewText(R.id.widget_item_3, "")
            } else {
                slotIds.forEachIndexed { i, viewId ->
                    val item = items.getOrNull(i)
                    if (item != null) {
                        val icon = when (item.urgency) {
                            UrgencyLevel.OVERDUE -> "🔴"
                            UrgencyLevel.URGENT_7D -> "🟠"
                            UrgencyLevel.SOON_30D -> "🟡"
                            UrgencyLevel.OK -> "🟢"
                        }
                        val daysTxt = item.daysRemaining?.let { d ->
                            when {
                                d < 0 -> "เกิน ${-d} วัน"
                                d == 0L -> "วันนี้"
                                else -> "อีก $d วัน"
                            }
                        } ?: ""
                        views.setTextViewText(viewId, "$icon ${item.title} ($daysTxt)")
                    } else {
                        views.setTextViewText(viewId, "")
                    }
                }
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }
}
