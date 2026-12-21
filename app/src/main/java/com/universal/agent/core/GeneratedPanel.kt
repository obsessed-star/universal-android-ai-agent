package com.universal.agent.core

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.widget.RemoteViews
import com.universal.agent.R
import org.json.JSONObject
import java.util.UUID

/** Declarative RemoteViews only. No code, web content, arbitrary resources or click intents. */
internal data class PanelDesign(val background: String, val rows: List<Row>) {
    data class Row(val text: String, val format: String, val color: String, val size: Int)
    fun encode(): String = JSONObject().put("background", background).put("rows",org.json.JSONArray(rows.map {
        JSONObject().put("text",it.text).put("format",it.format).put("color",it.color).put("size",it.size)
    })).toString()

    fun render(context: Context): RemoteViews = RemoteViews(context.packageName,R.layout.orbit_panel).apply {
        setInt(R.id.panel,"setBackgroundColor",Color.parseColor(background))
        removeAllViews(R.id.panel)
        for (row in rows) {
            val layout = if (row.format.isBlank()) R.layout.panel_label else R.layout.panel_clock
            addView(R.id.panel,RemoteViews(context.packageName,layout).apply {
                setTextColor(R.id.panel_item, Color.parseColor(row.color))
                setTextViewTextSize(R.id.panel_item,TypedValue.COMPLEX_UNIT_SP,row.size.toFloat())
                if (row.format.isBlank()) setTextViewText(R.id.panel_item,row.text)
                else {
                    setCharSequence(R.id.panel_item,"setFormat12Hour",row.format)
                    setCharSequence(R.id.panel_item,"setFormat24Hour",row.format)
                }
            })
        }
    }

    companion object {
        fun parse(json: JSONObject): PanelDesign? = runCatching {
            fun color(raw: String) = raw.also { require(Regex("#[a-fA-F0-9]{6}").matches(it)) }
            val array = json.getJSONArray("rows")
            require(array.length() in 1..4)
            val rows = (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                val text = item.optString("text","").trim()
                val format = item.optString("format","").trim()
                require(text.isNotEmpty() xor format.isNotEmpty())
                require(text.length <= 80 && text.none(Char::isISOControl))
                require(format.length <= 30 && format.all { it in "yMdEHhmsa :./,-" })
                require(format.isEmpty() || format.any(Char::isLetter))
                val size = item.optInt("size",18)
                require(size in 10..44)
                Row(text,format,color(item.getString("color")),size)
            }
            PanelDesign(color(json.getString("background")),rows)
        }.getOrNull()
    }
}

class GeneratedPanel : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PINNED) return super.onReceive(context,intent)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(context)
        if (id !in manager.getAppWidgetIds(component(context))) return
        val token = intent.getStringExtra("token") ?: return
        val design = decode(intent.getStringExtra("design")) ?: return
        val prefs = store(context)
        if (prefs.contains("design$id")) return
        manager.updateAppWidget(id,design.render(context))
        prefs.edit().putString("design$id",design.encode()).putString("token$id",token).apply()
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) decode(store(context).getString("design$id",null))?.let {
            manager.updateAppWidget(id,it.render(context))
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) store(context).edit().remove("design$id").remove("token$id").apply()
    }

    companion object {
        private const val PINNED = "com.universal.agent.PINNED"
        private fun component(c: Context) = ComponentName(c,GeneratedPanel::class.java)
        private fun store(c: Context) = c.getSharedPreferences("generated_panels",Context.MODE_PRIVATE)
        private fun decode(raw: String?) = raw?.let { runCatching { PanelDesign.parse(JSONObject(it)) }.getOrNull() }

        internal fun request(context: Context, design: PanelDesign): String {
            val manager = AppWidgetManager.getInstance(context)
            check(manager.isRequestPinAppWidgetSupported) { "Launcher cannot pin widgets." }
            val token = UUID.randomUUID().toString()
            val callback = Intent(context,GeneratedPanel::class.java).setAction(PINNED).setIdentifier(token)
                .putExtra("design",design.encode()).putExtra("token",token)
            val flags = PendingIntent.FLAG_ONE_SHOT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val result = PendingIntent.getBroadcast(context,0,callback,flags)
            val extras = Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW,design.render(context)) }
            check(manager.requestPinAppWidget(component(context),extras,result)) { "Launcher rejected widget request." }
            return token
        }

        internal fun pinned(context: Context, token: String): Boolean {
            val prefs = store(context)
            return AppWidgetManager.getInstance(context).getAppWidgetIds(component(context)).any { id ->
                prefs.getString("token$id",null) == token && decode(prefs.getString("design$id",null)) != null
            }
        }
    }
}
