package com.muezzin.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.muezzin.app.ui.Palette
import com.muezzin.app.ui.paletteFor
import java.time.LocalDate
import java.time.LocalTime

/** Widget and bar colors: same theme and appearance as the app (light/dark/auto/system). */
class WTheme(ctx: Context, s: AppSettings) {
    val light = paletteFor(s.colorTheme, false)
    val dark = paletteFor(s.colorTheme, true)
    /** For "follow system" we pass both colors and let the system swap them itself (Android 12+). */
    val dual = !s.autoTheme && s.theme == ThemeMode.SYSTEM
    private val nowDark = when {
        s.autoTheme -> LocalTime.now().let { isNight(it.hour * 60 + it.minute, s.darkFrom, s.darkTo) }
        s.theme == ThemeMode.DARK -> true
        s.theme == ThemeMode.LIGHT -> false
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
    val cur = if (nowDark) dark else light

    fun text(v: RemoteViews, id: Int, pick: (Palette) -> Color) {
        if (dual && Build.VERSION.SDK_INT >= 31) v.setColorInt(id, "setTextColor", pick(light).toArgb(), pick(dark).toArgb())
        else v.setTextColor(id, pick(cur).toArgb())
    }

    private val fontScale = s.fontScale

    /** Text size in dp (ignores the system font size) multiplied by the in-app font setting. */
    fun size(v: RemoteViews, id: Int, dp: Float) =
        v.setTextViewTextSize(id, android.util.TypedValue.COMPLEX_UNIT_DIP, dp * fontScale)

    fun tint(v: RemoteViews, id: Int, pick: (Palette) -> Color) {
        if (Build.VERSION.SDK_INT >= 31) {
            val l = if (dual) pick(light) else pick(cur)
            val d = if (dual) pick(dark) else pick(cur)
            v.setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(l.toArgb()), ColorStateList.valueOf(d.toArgb()))
        } else v.setInt(id, "setBackgroundColor", pick(cur).toArgb())
    }
}

/**
 * Home screen widget. The Chronometer countdown runs on its own,
 * and the data refreshes on every alarm (each prayer and midnight) and when the app is opened.
 */
object Widgets {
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
        ctx, 0, Intent(ctx, LauncherIcon.activityClass(ctx)), PendingIntent.FLAG_IMMUTABLE
    )

    private fun RemoteViews.countdown(id: Int, target: Long, format: String? = null) {
        val base = SystemClock.elapsedRealtime() + (target - System.currentTimeMillis())
        setChronometer(id, base, format, true)
        setChronometerCountDown(id, true)
    }

    /** Counts up from [start] on its own (from 00:00 at the prayer time), computed from timestamps on every refresh. */
    private fun RemoteViews.countUp(id: Int, start: Long, format: String? = null) {
        val base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - start)
        setChronometer(id, base, format, true)
        setChronometerCountDown(id, false)
    }

    /** The prayer's own countdown, or the time since the current prayer began during its first 20 minutes. */
    private fun RemoteViews.clock(id: Int, st: PrayerDisplay.State, countdownFormat: String?, elapsedFormat: String?) =
        if (st.showElapsed) countUp(id, st.currentStart, elapsedFormat) else countdown(id, st.next.time, countdownFormat)

    private val cells = listOf(R.id.cell0, R.id.cell1, R.id.cell2, R.id.cell3, R.id.cell4, R.id.cell5)
    private val names = listOf(R.id.name0, R.id.name1, R.id.name2, R.id.name3, R.id.name4, R.id.name5)
    private val timesIds = listOf(R.id.time0, R.id.time1, R.id.time2, R.id.time3, R.id.time4, R.id.time5)

    /** A quarter ring in the corner: a faint track with the progress between the previous and next prayer on top. */
    private fun ring(ctx: Context, color: Int, progress: Float): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val size = (72 * d).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = 14 * d
        val r = 56 * d
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w }
        val box = RectF(-r, size - r, r, size + r)
        p.color = color; p.alpha = 60
        c.drawArc(box, 270f, 90f, false, p)
        p.color = color; p.alpha = 255
        c.drawArc(box, 270f, 90f * progress.coerceAtLeast(0.02f), false, p)
        return bmp
    }

    fun next(ctx: Context, s: AppSettings) = RemoteViews(ctx.packageName, R.layout.widget_next).apply {
        val t = WTheme(ctx, s)
        val st = PrayerDisplay.of(s)
        val n = st.next
        t.size(this, R.id.lbl, 13f); t.size(this, R.id.prayer, 34f); t.size(this, R.id.time, 14f); t.size(this, R.id.countdown, 13f)
        if (st.showElapsed) setTextViewText(R.id.lbl, PrayerDisplay.elapsedLabel(st.current))
        setTextViewText(R.id.prayer, st.focus.ar)
        setTextViewText(R.id.time, Fmt.time(st.focusTime))
        clock(R.id.countdown, st, "بعد %s", "منذ %s")
        t.tint(this, R.id.root) { it.card }
        setImageViewBitmap(R.id.ring, ring(ctx, t.cur.accent.toArgb(), n.progress(System.currentTimeMillis())))
        setInt(R.id.moon, "setColorFilter", t.cur.accentText.toArgb())
        t.text(this, R.id.lbl) { it.accentText }
        t.text(this, R.id.prayer) { it.text }
        t.text(this, R.id.time) { it.muted }
        t.tint(this, R.id.countdown) { it.accent }
        t.text(this, R.id.countdown) { it.on }
        setOnClickPendingIntent(R.id.root, open(ctx))
    }

    fun times(ctx: Context, s: AppSettings) = RemoteViews(ctx.packageName, R.layout.widget_times).apply {
        val t = WTheme(ctx, s)
        val today = LocalDate.now()
        val st = PrayerDisplay.of(s)
        val day = PrayerCalc.day(s, today)
        t.size(this, R.id.hijri, 15f); t.size(this, R.id.sub, 12f); t.size(this, R.id.nextLabel, 12f); t.size(this, R.id.countdown, 20f)
        setTextViewText(R.id.hijri, PrayerCalc.hijriShort(today, s))
        setTextViewText(R.id.sub, "${s.place}، ${Fmt.weekday(today)}")
        setTextViewText(R.id.nextLabel, if (st.showElapsed) st.elapsedTitle else "${st.next.prayer.ar} بعد")
        clock(R.id.countdown, st, null, null)
        t.tint(this, R.id.root) { it.card }
        t.text(this, R.id.hijri) { it.accentText }
        t.text(this, R.id.sub) { it.muted }
        t.text(this, R.id.nextLabel) { it.muted }
        t.text(this, R.id.countdown) { it.text }
        Prayer.values().forEachIndexed { i, p ->
            val active = p == st.focus
            setTextViewText(names[i], p.ar)
            setTextViewText(timesIds[i], Fmt.time(day.times.getValue(p), false))
            t.size(this, names[i], 12f); t.size(this, timesIds[i], 14f)
            t.tint(this, cells[i]) { if (active) it.accent else it.card2 }
            t.text(this, names[i]) { if (active) it.on else it.muted }
            t.text(this, timesIds[i]) { if (active) it.on else it.text }
        }
        setOnClickPendingIntent(R.id.root, open(ctx))
    }

    fun list(ctx: Context, s: AppSettings) = RemoteViews(ctx.packageName, R.layout.widget_list).apply {
        val t = WTheme(ctx, s)
        val st = PrayerDisplay.of(s)
        val day = PrayerCalc.day(s, LocalDate.now())
        t.size(this, R.id.lbl, 13f); t.size(this, R.id.prayer, 22f); t.size(this, R.id.countdown, 15f)
        if (st.showElapsed) setTextViewText(R.id.lbl, PrayerDisplay.elapsedLabel(st.current))
        setTextViewText(R.id.prayer, "${st.focus.ar}، ${Fmt.time(st.focusTime)}")
        clock(R.id.countdown, st, null, null)
        t.tint(this, R.id.root) { it.card }
        t.text(this, R.id.lbl) { it.accentText }
        t.text(this, R.id.prayer) { it.text }
        t.tint(this, R.id.countdown) { it.accent }
        t.text(this, R.id.countdown) { it.on }
        Prayer.values().forEachIndexed { i, p ->
            val active = p == st.focus
            setTextViewText(names[i], p.ar)
            setTextViewText(timesIds[i], Fmt.time(day.times.getValue(p)))
            t.size(this, names[i], 15f); t.size(this, timesIds[i], 15f)
            setInt(cells[i], "setBackgroundResource", if (active) R.drawable.w_row else 0)
            if (active) t.tint(this, cells[i]) { it.accent }
            t.text(this, names[i]) { if (active) it.on else it.muted }
            t.text(this, timesIds[i]) { if (active) it.on else it.text }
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
