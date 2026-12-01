package com.muezzin.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import java.time.LocalDate

/**
 * ويدجت الشاشة الرئيسية. العدّاد التنازلي Chronometer يعمل بنفسه،
 * والبيانات تتحدّث مع كل منبّه (كل صلاة ومنتصف الليل) وعند فتح التطبيق.
 */
object Widgets {
    private const val LAVENDER = 0xFF9D8DF1.toInt()
    private const val TEXT_DARK = 0xFFF5F3FF.toInt()
    private const val MUTED_DARK = 0xFFA9A6C8.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val TEXT_LIGHT = 0xFF1A1740.toInt()
    private const val MUTED_LIGHT = 0xFF5E5A80.toInt()

    fun updateAll(ctx: Context, s: AppSettings) {
        val mgr = AppWidgetManager.getInstance(ctx)
        fun ids(c: Class<*>) = mgr.getAppWidgetIds(ComponentName(ctx, c))
        runCatching {
            ids(NextWidget::class.java).forEach { mgr.updateAppWidget(it, next(ctx, s)) }
            ids(TimesWidget::class.java).forEach { mgr.updateAppWidget(it, times(ctx, s)) }
            ids(ListWidget::class.java).forEach { mgr.updateAppWidget(it, list(ctx, s)) }
        }
    }

    private fun open(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    private fun RemoteViews.countdown(id: Int, target: Long) {
        val base = SystemClock.elapsedRealtime() + (target - System.currentTimeMillis())
        setChronometer(id, base, null, true)
        setChronometerCountDown(id, true)
    }

    private val cells = listOf(R.id.cell0, R.id.cell1, R.id.cell2, R.id.cell3, R.id.cell4)
    private val names = listOf(R.id.name0, R.id.name1, R.id.name2, R.id.name3, R.id.name4)
    private val timesIds = listOf(R.id.time0, R.id.time1, R.id.time2, R.id.time3, R.id.time4)

    fun next(ctx: Context, s: AppSettings) = RemoteViews(ctx.packageName, R.layout.widget_next).apply {
        val n = PrayerCalc.next(s)
        setTextViewText(R.id.prayer, n.prayer.ar)
        setTextViewText(R.id.time, Fmt.time(n.time))
        countdown(R.id.countdown, n.time)
        setOnClickPendingIntent(R.id.root, open(ctx))
    }

    fun times(ctx: Context, s: AppSettings) = RemoteViews(ctx.packageName, R.layout.widget_times).apply {
        val today = LocalDate.now()
        val n = PrayerCalc.next(s)
        val day = PrayerCalc.day(s, today)
        setTextViewText(R.id.hijri, PrayerCalc.hijriShort(today, s.hijriAdjust))
        setTextViewText(R.id.sub, "${s.place}، ${Fmt.weekday(today)}")
        setTextViewText(R.id.nextLabel, "${n.prayer.ar} بعد")
        countdown(R.id.countdown, n.time)
        Prayer.values().forEachIndexed { i, p ->
            val active = p == n.prayer
            setTextViewText(names[i], p.ar)
            setTextViewText(timesIds[i], Fmt.time(day.times.getValue(p), false))
            setInt(cells[i], "setBackgroundResource", if (active) R.drawable.w_cell_active else R.drawable.w_cell)
            setTextColor(names[i], if (active) WHITE else MUTED_DARK)
            setTextColor(timesIds[i], if (active) WHITE else TEXT_DARK)
        }
        setOnClickPendingIntent(R.id.root, open(ctx))
    }

    fun list(ctx: Context, s: AppSettings) = RemoteViews(ctx.packageName, R.layout.widget_list).apply {
        val n = PrayerCalc.next(s)
        val day = PrayerCalc.day(s, LocalDate.now())
        setTextViewText(R.id.prayer, "${n.prayer.ar}، ${Fmt.time(n.time)}")
        countdown(R.id.countdown, n.time)
        Prayer.values().forEachIndexed { i, p ->
            val active = p == n.prayer
            setTextViewText(names[i], p.ar)
            setTextViewText(timesIds[i], Fmt.time(day.times.getValue(p)))
            setInt(cells[i], "setBackgroundResource", if (active) R.drawable.w_row_active_light else 0)
            setTextColor(names[i], if (active) TEXT_LIGHT else MUTED_LIGHT)
            setTextColor(timesIds[i], if (active) TEXT_LIGHT else MUTED_LIGHT)
        }
        setOnClickPendingIntent(R.id.root, open(ctx))
    }
}

abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        async(ctx) { Widgets.updateAll(ctx, it) }
    }
}

class NextWidget : BaseWidget()
class TimesWidget : BaseWidget()
class ListWidget : BaseWidget()
