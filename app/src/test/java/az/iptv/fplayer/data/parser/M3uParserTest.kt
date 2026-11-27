package az.iptv.fplayer.data.parser

import org.junit.Assert.*
import org.junit.Test

class M3uParserTest {
    @Test fun missingUrlDoesNotAttachTheNextChannelToStaleMetadata() {
        val groups = M3uParser.parse("""
            #EXTM3U
            #EXTINF:-1 group-title="Wrong",Missing
            #EXTVLCOPT:http-user-agent=Old agent
            #EXTINF:-1 tvg-id="two" group-title="News",Correct
            https://example.com/two.ts
        """.trimIndent())
        val channel = groups.single().channels.single()
        assertEquals("Correct", channel.name)
        assertEquals("News", channel.group)
        assertEquals("https://example.com/two.ts", channel.url)
    }

    @Test fun preservesQuotedCommasGroupAndRequestHeaders() {
        val channel = M3uParser.parse("""
            #EXTM3U
            #EXTINF:-1 tvg-id="one" group-title="News, World",News, Live
            #EXTVLCOPT:http-user-agent=TV Box
            #EXTVLCOPT:http-referrer=https://example.com/
            https://example.com/one.ts
        """.trimIndent()).single().channels.single()
        assertEquals("News, World", channel.group)
        assertEquals("News, Live", channel.name)
        assertTrue(channel.url.contains("User-Agent=TV+Box"))
        assertTrue(channel.url.contains("Referer=https%3A%2F%2Fexample.com%2F"))
    }

    @Test fun largePlaylistKeepsOrderAndChannelCount() {
        val content = buildString {
            appendLine("#EXTM3U")
            repeat(20_000) { index ->
                appendLine("#EXTINF:-1 tvg-id=\"$index\" group-title=\"TV\",Channel $index")
                appendLine("https://example.com/$index.ts")
            }
        }
        val channels = M3uParser.parse(content).single().channels
        assertEquals(20_000, channels.size)
        assertEquals("0", channels.first().id)
        assertEquals("19999", channels.last().id)
    }
}
