package az.iptv.fplayer.data.repository

import az.iptv.fplayer.data.model.Channel
import az.iptv.fplayer.data.model.ChannelGroup
import org.junit.Assert.*
import org.junit.Test

class VodSearchTest {
    private val groups = listOf(
        ChannelGroup("Filmler", listOf(Channel("1", "İstanbul Gecesi", "one"), Channel("2", "Çağrı", "two"))),
        ChannelGroup("Bilim Kurgu", listOf(Channel("3", "Uzay Yolculuğu", "three")))
    )

    @Test fun emptyQueryPreservesCatalogAndOrder() {
        assertSame(groups, searchVodGroups(groups, "  "))
    }

    @Test fun matchesCaseAndTurkishAccents() {
        assertEquals("İstanbul Gecesi", searchVodGroups(groups, "ISTANBUL").single().channels.single().name)
        assertEquals("Çağrı", searchVodGroups(groups, "cagri").single().channels.single().name)
    }

    @Test fun searchesAllCategoriesAndRequiresEveryWord() {
        assertEquals("Uzay Yolculuğu", searchVodGroups(groups, "bilim uzay").single().channels.single().name)
        assertTrue(searchVodGroups(groups, "uzay gecesi").isEmpty())
    }

    @Test fun unknownTitleReturnsNoResults() {
        assertTrue(searchVodGroups(groups, "not in the catalog").isEmpty())
    }
}
