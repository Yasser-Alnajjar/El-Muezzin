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
    /** 1080 px wide: the width WhatsApp and most apps show and keep, so the text is not resampled sideways. */
    private const val W = 1080
    private const val MARGIN = 64
    private const val PAD = 64
    private const val GAP = 36
    private const val MAX_H = 9000
    /** A Quran share fits in one image when the image stays at most this tall (a page does; a quarter does not). */
    private const val ONE_IMAGE_H = 2880
    /** Each image of a split Quran share stays at most this tall, so apps that downscale long images keep the text sharp. */
    private const val PART_H = 4096
    private const val BODY_SIZE = 52f
    private const val BODY_SPACING = 1.75f

    /** The place of the share images; must match res/xml/share_paths.xml. */
    private fun dir(ctx: Context) = File(ctx.cacheDir, "share").apply { mkdirs() }

    // Subpixel positioning keeps the joined Arabic letters and the small diacritics where the font puts them
    private fun paint(color: Int, size: Float, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        this.color = color; textSize = size
        typeface = Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun layout(text: CharSequence, p: TextPaint, width: Int, align: Layout.Alignment, spacing: Float, maxLines: Int = Int.MAX_VALUE): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width)
            .setAlignment(align).setLineSpacing(0f, spacing).setIncludePad(false)
            .setTextDirection(android.text.TextDirectionHeuristics.RTL)
            .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).build()

    private const val INNER = W - 2 * MARGIN - 2 * PAD

    /** Everything on the card except the main text, laid out. */
    private class Frame(val title: StaticLayout, val source: StaticLayout, val brand: StaticLayout, val note: StaticLayout?) {
        /** Card height without the main text. */
        val fixed = PAD * 2 + brand.height + GAP * 2 + title.height + GAP + 4 + GAP + (note?.let { GAP + it.height } ?: 0) + GAP + source.height
    }

    private fun frame(it: SearchItem, st: ShareStyle) = Frame(
        title = layout(it.title, paint(st.accentText, 54f, true), INNER, Layout.Alignment.ALIGN_CENTER, 1.2f, 3),
        source = layout(it.source, paint(st.muted, 32f), INNER, Layout.Alignment.ALIGN_CENTER, 1.2f, 2),
        brand = layout(ShareText.APP, paint(st.accent, 40f, true), INNER, Layout.Alignment.ALIGN_CENTER, 1f),
        note = it.note?.takeIf { n -> n.isNotBlank() }?.let { n -> layout(n, paint(st.muted, 32f), INNER, Layout.Alignment.ALIGN_CENTER, 1.5f, 6) }
    )

    private fun bodyText(it: SearchItem) = if (it.kind == HitKind.AYAH) "﴿${it.body}﴾" else it.body

    /** Height of the image for [it] at the full font size, without any shrinking. */
    private fun naturalHeight(it: SearchItem, st: ShareStyle): Int =
        frame(it, st).fixed + layout(bodyText(it), paint(st.text, BODY_SIZE), INNER, Layout.Alignment.ALIGN_CENTER, BODY_SPACING).height + MARGIN * 2

    /** Draws the card image for [it]: the app name, the title, the content, the note and the source. */
    fun render(it: SearchItem, st: ShareStyle): Bitmap {
        val f = frame(it, st)
        val title = f.title; val source = f.source; val brand = f.brand; val note = f.note
        val bodyText = bodyText(it)
        val gap = GAP
        val room = (MAX_H - (f.fixed + MARGIN * 2)).coerceAtLeast(400)
        // The largest font that fits; a very long text is shrunk first and only then cut with "…"
        var size = if (it.kind == HitKind.SURAH) 64f else BODY_SIZE
        var body = layout(bodyText, paint(st.text, size), INNER, Layout.Alignment.ALIGN_CENTER, BODY_SPACING)
        while (body.height > room && size > 30f) {
            size -= 2f
            body = layout(bodyText, paint(st.text, size), INNER, Layout.Alignment.ALIGN_CENTER, BODY_SPACING)
        }
        if (body.height > room) {
            var lines = body.lineCount
            while (lines > 1 && body.getLineBottom(lines - 1) > room) lines--
            body = layout(bodyText, paint(st.text, size), INNER, Layout.Alignment.ALIGN_CENTER, BODY_SPACING, lines)
        }
        val cardH = f.fixed + body.height
        val h = (cardH + MARGIN * 2).coerceIn(900, MAX_H + MARGIN * 2)

        val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
        bmp.setHasAlpha(false) // fully opaque: no alpha channel for apps to flatten onto black
        val c = Canvas(bmp)
        // Dithering keeps the soft glow from banding once a messaging app re-encodes the picture as JPEG
        val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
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

    /**
     * The share images for the ayahs of [sel]: one image when they fit comfortably, otherwise two (or, for a very long
     * selection, more), each made of whole ayahs and following on from the one before. [item] makes the card of one
     * part (a sub-selection of [sel]); [part]/[of] number the images when there are several.
     */
    fun quranParts(sel: QuranSelection, ayahsOf: (Int) -> List<Ayah>, st: ShareStyle,
                   item: (part: QuranSelection, index: Int, of: Int) -> SearchItem): List<SearchItem> {
        val refs = sel.refs(ayahsOf)
        if (refs.isEmpty()) return listOf(item(sel, 0, 1))
        val measure = paint(st.text, BODY_SIZE)
        val textOf = HashMap<AyahRef, String>()
        for ((s, from, to) in sel.segments()) for (a in ayahsOf(s)) if (a.num in from..to) textOf[AyahRef(s, a.num)] = a.text
        val weights = refs.map { r -> measure.measureText("${textOf[r].orEmpty()} ﴿${Fmt.ar(r.ayah)}﴾ ").toInt().coerceAtLeast(1) }
        fun sub(r: IntRange) = QuranSelection(refs[r.first], refs[r.last])
        val one = refs.indices
        val parts = if (naturalHeight(item(sel, 0, 1), st) <= ONE_IMAGE_H) listOf(one)
        else ShareSplit.plan(weights, fits = { r -> r != one && naturalHeight(item(sub(r), 0, 2), st) <= PART_H })
        return parts.mapIndexed { i, r -> item(sub(r), i, parts.size) }
    }

    /**
     * "الصورة ١ من ٢" on its own line under the source when a share is split over several images, nothing otherwise.
     * Its own line, because a separator dot next to Arabic digits reads as a zero (٠).
     */
    fun partSuffix(index: Int, of: Int) = if (of > 1) "\nالصورة ${Fmt.ar(index + 1)} من ${Fmt.ar(of)}" else ""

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
    fun renderToFile(ctx: Context, it: SearchItem, st: ShareStyle): File = renderToFiles(ctx, listOf(it), st).single()

    /** Writes the cards (lossless PNG, full resolution) to the share cache folder, in order. Old share files are cleaned. */
    fun renderToFiles(ctx: Context, items: List<SearchItem>, st: ShareStyle): List<File> {
        val d = dir(ctx)
        val now = System.currentTimeMillis()
        d.listFiles()?.forEach { f -> if (now - f.lastModified() > 60 * 60 * 1000L) f.delete() }
        return items.mapIndexed { i, it ->
            val suffix = if (items.size > 1) "_${i + 1}of${items.size}" else ""
            val f = File(d, "muezzin_${it.id.replace(':', '_')}$suffix.png")
            val bmp = render(it, st)
            try { f.outputStream().use { o -> check(bmp.compress(Bitmap.CompressFormat.PNG, 100, o)) { "PNG encoding failed" } } } finally { bmp.recycle() }
            f
        }
    }

    /** Share as image: makes the card and opens the share sheet with it. Does nothing until the user picks an app there. */
    suspend fun shareImage(ctx: Context, it: SearchItem, st: ShareStyle): ShareOutcome = shareImages(ctx, st) { listOf(it) }

    /**
     * Share several images at once, in order (a long Quran share split into parts). [items] runs off the main thread.
     * One image goes as a plain single share, so every app that took it before still does.
     */
    suspend fun shareImages(ctx: Context, st: ShareStyle, items: () -> List<SearchItem>): ShareOutcome {
        return try {
            val (list, files) = withContext(Dispatchers.Default) { val l = items(); l to renderToFiles(ctx, l, st) }
            if (files.isEmpty()) return ShareOutcome.FAILED
            val uris = files.map { f -> FileProvider.getUriForFile(ctx, "${ctx.packageName}.share", f) }
            val title = list.first().title
            val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
            else Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)) }
            send.apply {
                type = "image/png"
                putExtra(Intent.EXTRA_TITLE, title)
                clipData = ClipData.newRawUri(title, uris[0]).also { c -> uris.drop(1).forEach { u -> c.addItem(ClipData.Item(u)) } }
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
