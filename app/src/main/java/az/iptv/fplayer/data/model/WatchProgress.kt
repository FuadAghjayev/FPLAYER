package az.iptv.fplayer.data.model

import java.security.MessageDigest

data class WatchProgress(val positionMs: Long, val durationMs: Long, val updatedAtMs: Long)

fun formatWatchPosition(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0L) / 1000
    val minutes = seconds / 60
    val remainder = (seconds % 60).toString().padStart(2, '0')
    return if (minutes >= 60) "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}:$remainder"
    else "$minutes:$remainder"
}

fun watchHistoryKey(playlistId: String, channel: Channel): String {
    val bytes = MessageDigest.getInstance("SHA-256")
        .digest("$playlistId|${channel.contentType}|${channel.id}".toByteArray(Charsets.UTF_8))
    val hex = "0123456789abcdef"
    return CharArray(bytes.size * 2).apply {
        bytes.forEachIndexed { index, byte ->
            this[index * 2] = hex[(byte.toInt() and 0xff) ushr 4]
            this[index * 2 + 1] = hex[byte.toInt() and 0x0f]
        }
    }.concatToString()
}

fun updateWatchHistory(
    history: Map<String, WatchProgress>, key: String, progress: WatchProgress, ended: Boolean = false
): Map<String, WatchProgress> {
    val completed = ended || (progress.durationMs > 0 &&
        progress.positionMs >= progress.durationMs * 0.95 &&
        progress.durationMs - progress.positionMs <= 30_000)
    if (completed) return history - key
    // A pending source reports zero: never overwrite an existing bookmark with that temporary value.
    if (progress.positionMs < 5_000) return history
    return (history + (key to progress)).entries.sortedByDescending { it.value.updatedAtMs }
        .take(300).associate { it.toPair() }
}
