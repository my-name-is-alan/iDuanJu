package app.iduanju.data

import app.iduanju.core.hongguo.HGSeriesDetail
import app.iduanju.core.hongguo.HGStream

/**
 * One-shot handoff for rich-detail video cards.
 *
 * The detail page must not own an inline ExoPlayer: tapping a card registers the already
 * validated block stream here and navigates to the normal player route. The player route peeks
 * the entry while mounting; it can be forgotten when leaving to keep memory bounded.
 */
object DirectPlaybackStore {
    data class Entry(val detail: HGSeriesDetail, val stream: HGStream)

    private const val MAX_ENTRIES = 24
    private val entries = object : LinkedHashMap<String, Entry>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun put(detail: HGSeriesDetail, stream: HGStream) {
        entries[detail.seriesId] = Entry(detail, stream)
    }

    @Synchronized
    fun peek(seriesId: String): Entry? = entries[seriesId]

    @Synchronized
    fun forget(seriesId: String) {
        entries.remove(seriesId)
    }
}
