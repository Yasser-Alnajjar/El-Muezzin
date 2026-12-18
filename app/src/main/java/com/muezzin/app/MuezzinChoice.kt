package com.muezzin.app

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import com.muezzin.app.Store.K

/**
 * The default Muezzin (adhan sound) for all prayers, and each prayer's own choice when it differs.
 * Fajr is the exception: it has its own adhan, so with no choice of its own it plays [Sounds.FAJR_DEFAULT], not the default Muezzin.
 *
 * Storage: `snd_all` holds the default; `<PRAYER>_snd` holds a prayer's own choice (absent = follows the default).
 * Before `snd_all` existed every prayer stored its sound on its own, so a missing `snd_all` means the old layout,
 * which [resolve] reads without changing what any prayer plays (see [migratedDefault]).
 */
object MuezzinChoice {
    data class Resolved(val default: String, val own: Map<Prayer, String>) {
        /** Fajr's own choice, else its own default adhan ([Sounds.FAJR_DEFAULT]); every other prayer follows [default]. */
        fun soundOf(p: Prayer): String = own[p] ?: if (p == Prayer.FAJR) Sounds.FAJR_DEFAULT else default
        fun isOwn(p: Prayer): Boolean = p in own
    }

    /**
     * [storedDefault]: the saved default, or null in the old layout. [stored]: each prayer's saved sound (null = none).
     * In the old layout the default becomes the sound most of the five obligatory prayers use, and only the prayers
     * whose saved sound differs from it stay as their own choice, so every prayer keeps the sound it had.
     */
    fun resolve(storedDefault: String?, stored: Map<Prayer, String?>): Resolved {
        val saved = stored.mapNotNull { (p, v) -> v?.let { p to Sounds.normalize(it) } }.toMap()
        if (storedDefault != null) return Resolved(Sounds.normalize(storedDefault), saved)
        val def = migratedDefault(saved)
        return Resolved(def, saved.filterValues { it != def })
    }

    /** The sound most obligatory prayers use (an unsaved prayer uses [Sounds.DEFAULT]); a tie keeps [Sounds.DEFAULT] if it is tied, else the earliest prayer's. */
    fun migratedDefault(saved: Map<Prayer, String>): String {
        val fard = Prayer.values().filter { it.fard }.map { saved[it] ?: Sounds.DEFAULT }
        val counts = fard.groupingBy { it }.eachCount()
        val top = counts.values.maxOrNull() ?: return Sounds.DEFAULT
        if (counts[Sounds.DEFAULT] == top) return Sounds.DEFAULT
        return fard.first { counts[it] == top }
    }

    fun read(p: Preferences): Resolved = resolve(p[K.sndAll], Prayer.values().associateWith { p[K.snd(it)] })

    /** Saves the default if it was never saved (old layout), keeping what every prayer plays. */
    private fun keep(pr: MutablePreferences): Resolved {
        val r = read(pr)
        if (pr[K.sndAll] == null) {
            pr[K.sndAll] = r.default
            Prayer.values().forEach { if (!r.isOwn(it)) pr.remove(K.snd(it)) }
        }
        return r
    }

    fun setDefault(pr: MutablePreferences, id: String) { keep(pr); pr[K.sndAll] = id }
    fun setOwn(pr: MutablePreferences, p: Prayer, id: String) { keep(pr); pr[K.snd(p)] = id }
    fun clearOwn(pr: MutablePreferences, p: Prayer) { keep(pr); pr.remove(K.snd(p)) }
    fun forget(pr: MutablePreferences, id: String) {
        val r = keep(pr)
        if (r.default == id) pr[K.sndAll] = Sounds.DEFAULT
        Prayer.values().forEach { if (r.own[it] == id) pr.remove(K.snd(it)) }
    }
}
