package com.dew.ytclone.data

import com.dew.ytclone.data.innertube.InnerTube
import com.dew.ytclone.data.innertube.Parser
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.model.Paged
import org.schabi.newpipe.extractor.Page

/** Extra feeds not covered by [Repository]. */
object FeedsExtra {
    /** YouTube "destination" channels used by the Music / Live / Gaming / News / Sports home tabs. */
    val destinations = mapOf(
        "Music" to "UC-9-kyTW8ZkZNDHQJ6FgpwQ",
        "Live" to "UC4R8DWoMoI7CAwX8_LjQHig",
        "Gaming" to "UCOpNcN46UbXVtpKMrmU4Abg",
        "News" to "UCYfdidRxbB8Qhf0Nx7ioOYw",
        "Sports" to "UCEgdi0XIXXZ-qJOFPf4JSKw",
    )

    /**
     * Feed of a destination tab. [next] is a continuation String (InnerTube) or a NewPipe [Page]
     * when the destination page produced nothing and the search fallback is used.
     */
    suspend fun destination(tab: String, next: Any? = null): Paged<FeedItem> {
        if (next is Page) return Repository.search("$tab india", next)
        val id = destinations[tab] ?: return Repository.search("$tab india", null)
        val r = runCatching {
            if (next is String) {
                val json = InnerTube.browseContinuation(next)
                val p = Parser().parse(json.opt("onResponseReceivedActions") ?: json)
                Paged(p.items, p.continuation)
            } else {
                val p = Parser().parse(InnerTube.browse(id))
                Paged(p.items, p.continuation)
            }
        }.getOrNull()
        val hasContent = r != null && r.items.any { it is FeedItem.Video || it is FeedItem.ShortsShelf }
        if (hasContent) return r!!
        if (next is String) return Paged(emptyList(), null)
        return Repository.search("$tab india", null)
    }
}
