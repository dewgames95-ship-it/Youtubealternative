package com.dew.ytclone

import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.innertube.InnerTube
import com.dew.ytclone.data.innertube.Parser
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.net.NewPipeDownloader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

/** Live network smoke tests for the data layer (run: ./gradlew testDebugUnitTest). */
class DataLayerTest {
    companion object {
        @BeforeClass @JvmStatic fun init() { NewPipe.init(NewPipeDownloader, Localization("en", "IN"), ContentCountry("IN")) }
    }

    private fun summary(items: List<FeedItem>) = items.groupingBy { it::class.simpleName }.eachCount()

    @Test fun search() = runBlocking {
        val r = Repository.search("cloudflare kya hai")
        println("search: ${summary(r.items)} next=${r.next != null}")
        (r.items.firstOrNull { it is FeedItem.Video } as? FeedItem.Video)?.video?.let { println("  first: $it") }
        assertTrue(r.items.isNotEmpty())
        val more = Repository.search("cloudflare kya hai", r.next)
        println("search page2: ${more.items.size}")
    }

    @Test fun suggestions() = runBlocking {
        val s = Repository.suggestions("cloudfl"); println("suggest: $s"); assertTrue(s.isNotEmpty())
    }

    @Test fun stream() = runBlocking {
        val d = Repository.stream("dQw4w9WgXcQ")
        println("stream: ${d.title} | ${d.channelName} | ${d.subscribers} | views=${d.views} likes=${d.likes} | v=${d.videoStreams.size} a=${d.audioStreams.size} related=${d.related.size}")
        d.videoStreams.take(20).forEach { println("   v ${it.label} ${it.mime} only=${it.videoOnly} itag=${it.itag}") }
        d.audioStreams.take(5).forEach { println("   a ${it.label} ${it.mime}") }
        assertTrue(d.videoStreams.isNotEmpty())
    }

    @Test fun comments() = runBlocking {
        val c = Repository.comments("dQw4w9WgXcQ"); println("comments: ${c.items.size} first=${c.items.firstOrNull()}")
        assertTrue(c.items.isNotEmpty())
    }

    @Test fun channel() = runBlocking {
        val c = Repository.channel("UCX6OQ3DkcsbYNE6H8uQQuVA")
        println("channel: ${c.name} ${c.subscribers} tabs=${c.tabs.keys} videos=${c.videos.items.size} banner=${c.banner != null}")
        assertTrue(c.videos.items.isNotEmpty())
    }

    @Test fun destinationParse() = runBlocking {
        for (id in listOf("UC-9-kyTW8ZkZNDHQJ6FgpwQ", "UC4R8DWoMoI7CAwX8_LjQHig", "UCOpNcN46UbXVtpKMrmU4Abg")) {
            val p = Parser().parse(InnerTube.browse(id))
            println("browse $id: ${summary(p.items)} cont=${p.continuation != null}")
            p.items.filterIsInstance<FeedItem.Video>().take(2).forEach { println("   ${it.video}") }
        }
    }

    @Test fun homeAnon() = runBlocking {
        val p = Parser().parse(InnerTube.browse("FEwhat_to_watch"))
        println("home anon: ${summary(p.items)} cont=${p.continuation != null}")
    }
}

class StreamFetchTest {
    @Test fun streamBytes() = runBlocking {
        NewPipe.init(NewPipeDownloader, Localization("en", "IN"), ContentCountry("IN"))
        val d = Repository.stream("cRHGNUT20FI")
        for (s in listOf(d.videoStreams.first { it.mime == "video/mp4" && it.height <= 720 }, d.audioStreams.first { it.mime == "audio/mp4" })) {
            val req = okhttp3.Request.Builder().url(s.url).header("User-Agent", com.dew.ytclone.data.net.Http.UA).header("Range", "bytes=0-99999").build()
            com.dew.ytclone.data.net.Http.client.newCall(req).execute().use { r -> println("fetch ${s.label} ${s.mime}: HTTP ${r.code} bytes=${r.body?.bytes()?.size}") }
        }
    }
}
