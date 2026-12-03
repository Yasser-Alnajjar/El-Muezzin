package com.muezzin.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Colors of the share image, taken from the palette the user currently has so the image looks like the app. */
data class ShareStyle(
    val bg: Int, val card: Int, val line: Int, val text: Int, val muted: Int, val accent: Int, val accentText: Int, val glow: Int
)

/** What happened: the share sheet opened ([IMAGE], [TEXT]), nothing could take it so the text was copied ([COPIED]), or it failed. */
enum class ShareOutcome { IMAGE, TEXT, COPIED, FAILED }

/** The plain-text part of a share. Pure, so it is unit-tested. */
object ShareText {
    const val APP = "المؤذن"

    /** Plain text of the item: the content as stored, with its surah and ayah number (Quran) or its title/group (azkar). */

    fun of(it: SearchItem): String = buildString {
        when (it.kind) {
            HitKind.AYAH -> {
                append("﴿").append(it.body).append("﴾\n")
                append("— ").append(it.title)
            }
            HitKind.RANGE -> {
                append(it.body).append("\n— ").append(it.title)
            }
            HitKind.SURAH -> {
                append(it.title).append("\n").append(it.body).append("\n").append(it.source)
            }
            HitKind.DHIKR -> {
                append(it.title).append("\n\n").append(it.body)
                if (it.count > 1) append("\n\nالعدد: ").append(Fmt.ar(it.count)).append(" مرات")
                if (!it.note.isNullOrBlank()) append("\n\n").append(it.note)
                if (it.source != it.title) append("\n— ").append(it.source)
            }
        }
    }
}

object Share {
    private const val W = 1080
    private const val MARGIN = 64
    private const val PAD = 64
    private const val MAX_H = 9000

    /** The place of the share images; must match res/xml/share_paths.xml. */
    private fun dir(ctx: Context) = File(ctx.cacheDir, "share").apply { mkdirs() }

    private fun paint(color: Int, size: Float, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; textSize = size
        typeface = Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun layout(text: CharSequence, p: TextPaint, width: Int, align: Layout.Alignment, spacing: Float, maxLines: Int = Int.MAX_VALUE): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width)
            .setAlignment(align).setLineSpacing(0f, spacing).setIncludePad(false)
            .setTextDirection(android.text.TextDirectionHeuristics.RTL)
            .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).build()

    /** Draws the card image for [it]: the app name, the title, the content, the note and the source. */
    fun render(it: SearchItem, st: ShareStyle): Bitmap {
        val inner = W - 2 * MARGIN - 2 * PAD
        val title = layout(it.title, paint(st.accentText, 54f, true), inner, Layout.Alignment.ALIGN_CENTER, 1.2f, 3)
        val bodyText = if (it.kind == HitKind.AYAH) "﴿${it.body}﴾" else it.body
        val noteText = it.note?.takeIf { n -> n.isNotBlank() }
        val source = layout(it.source, paint(st.muted, 32f), inner, Layout.Alignment.ALIGN_CENTER, 1.2f, 2)
        val brand = layout(ShareText.APP, paint(st.accent, 40f, true), inner, Layout.Alignment.ALIGN_CENTER, 1f)
        val note = noteText?.let { n -> layout(n, paint(st.muted, 32f), inner, Layout.Alignment.ALIGN_CENTER, 1.5f, 6) }
        val gap = 36
        val fixed = MARGIN * 2 + PAD * 2 + brand.height + gap * 2 + title.height + gap + 4 + gap +
            (note?.let { gap + it.height } ?: 0) + gap + source.height + gap
        val room = (MAX_H - fixed).coerceAtLeast(400)
        // The largest font that fits; a very long text is shrunk first and only then cut with "…"
        var size = if (it.kind == HitKind.SURAH) 64f else 52f
        var body = layout(bodyText, paint(st.text, size), inner, Layout.Alignment.ALIGN_CENTER, 1.75f)
        while (body.height > room && size > 30f) {
            size -= 2f
            body = layout(bodyText, paint(st.text, size), inner, Layout.Alignment.ALIGN_CENTER, 1.75f)
        }
        if (body.height > room) {
            var lines = body.lineCount
            while (lines > 1 && body.getLineBottom(lines - 1) > room) lines--
            body = layout(bodyText, paint(st.text, size), inner, Layout.Alignment.ALIGN_CENTER, 1.75f, lines)
        }
        val cardH = PAD * 2 + brand.height + gap * 2 + title.height + gap + 4 + gap + body.height +
            (note?.let { gap + it.height } ?: 0) + gap + source.height
        val h = (cardH + MARGIN * 2).coerceIn(900, MAX_H + MARGIN * 2)

        val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(st.bg)
        fill.shader = RadialGradient(W / 2f, 0f, W * 0.9f, st.glow, st.bg, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), h.toFloat(), fill)
        fill.shader = null

        val card = RectF(MARGIN.toFloat(), MARGIN.toFloat(), (W - MARGIN).toFloat(), (h - MARGIN).toFloat())
        fill.color = st.card
        c.drawRoundRect(card, 56f, 56f, fill)
        fill.style = Paint.Style.STROKE; fill.strokeWidth = 3f; fill.color = st.line
        c.drawRoundRect(card, 56f, 56f, fill)
        fill.style = Paint.Style.FILL

        var y = MARGIN + PAD
        fun drawAt(l: StaticLayout) {
            c.save(); c.translate((MARGIN + PAD).toFloat(), y.toFloat()); l.draw(c); c.restore(); y += l.height
        }
        drawAt(brand); y += gap
        ornament(c, W / 2f, y.toFloat(), st); y += gap
        drawAt(title); y += gap
        fill.color = st.line; c.drawRect((W / 2f) - 90f, y.toFloat(), (W / 2f) + 90f, y + 4f, fill); y += 4 + gap
        drawAt(body)
        if (note != null) { y += gap; drawAt(note) }
        y += gap; drawAt(source)
        return bmp
    }

    /** A small diamond between two lines. */
    private fun ornament(c: Canvas, cx: Float, top: Float, st: ShareStyle) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = st.accent }
        val cy = top
        val d = Path().apply { moveTo(cx, cy - 10f); lineTo(cx + 10f, cy); lineTo(cx, cy + 10f); lineTo(cx - 10f, cy); close() }
        c.drawPath(d, p)
        p.color = st.line
        c.drawRect(cx - 190f, cy - 1.5f, cx - 30f, cy + 1.5f, p)
        c.drawRect(cx + 30f, cy - 1.5f, cx + 190f, cy + 1.5f, p)
    }

    /** Writes the card to the share cache folder and returns it. Old share files are cleaned. */
    fun renderToFile(ctx: Context, it: SearchItem, st: ShareStyle): File {
        val d = dir(ctx)
        val now = System.currentTimeMillis()
        d.listFiles()?.forEach { f -> if (now - f.lastModified() > 60 * 60 * 1000L) f.delete() }
        val f = File(d, "muezzin_${it.id.replace(':', '_')}.png")
        val bmp = render(it, st)
        try { f.outputStream().use { o -> check(bmp.compress(Bitmap.CompressFormat.PNG, 100, o)) { "PNG encoding failed" } } } finally { bmp.recycle() }
        return f
    }

    /** Share as image: makes the card and opens the share sheet with it. Does nothing until the user picks an app there. */
    suspend fun shareImage(ctx: Context, it: SearchItem, st: ShareStyle): ShareOutcome {
        return try {
            val file = withContext(Dispatchers.Default) { renderToFile(ctx, it, st) }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.share", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, it.title)
                clipData = ClipData.newRawUri(it.title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (launch(ctx, send)) ShareOutcome.IMAGE else ShareOutcome.FAILED
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { ShareOutcome.FAILED }
    }

    /** Share as text: the share sheet with selectable text; if no app can take it, the text is copied to the clipboard instead. */
    fun shareText(ctx: Context, it: SearchItem): ShareOutcome {
        val text = ShareText.of(it)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text); putExtra(Intent.EXTRA_SUBJECT, it.title)
        }
        if (launch(ctx, send)) return ShareOutcome.TEXT
        return try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(it.title, text))
            ShareOutcome.COPIED
        } catch (e: RuntimeException) { ShareOutcome.FAILED }
    }

    private fun launch(ctx: Context, send: Intent): Boolean = try {
        val chooser = Intent.createChooser(send, "مشاركة").apply {
            if (ctx !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(chooser)
        true
    } catch (e: ActivityNotFoundException) { false } catch (e: SecurityException) { false } catch (e: RuntimeException) { false }
}
