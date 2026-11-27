package az.iptv.fplayer.data.repository

import az.iptv.fplayer.data.model.ChannelGroup
import java.text.Normalizer
import java.util.Locale

private val accents = Regex("\\p{M}+")
private val spaces = Regex("\\s+")
private fun String.searchText(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
    .replace(accents, "").lowercase(Locale.ROOT).replace('ı', 'i')

fun searchVodGroups(groups: List<ChannelGroup>, query: String): List<ChannelGroup> {
    val terms = query.trim().searchText().split(spaces).filter { it.isNotBlank() }
    if (terms.isEmpty()) return groups
    return groups.mapNotNull { group ->
        val category = group.name.searchText()
        val matching = group.channels.filter { channel ->
            val text = channel.name.searchText() + " " + category
            terms.all(text::contains)
        }
        if (matching.isEmpty()) null else group.copy(channels = matching)
    }
}
