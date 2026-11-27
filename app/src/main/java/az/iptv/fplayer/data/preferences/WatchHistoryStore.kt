package az.iptv.fplayer.data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import az.iptv.fplayer.data.model.WatchProgress
import az.iptv.fplayer.data.model.updateWatchHistory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject

private val Context.watchHistoryDataStore by preferencesDataStore(name = "watch_history")

/** App lifetime writer: a navigation/Activity cancellation must not discard the final bookmark. */
class WatchHistoryStore(context: Context) {
    private val dataStore = context.applicationContext.watchHistoryDataStore
    private val key = stringPreferencesKey("progress")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commands = Channel<Command>(Channel.UNLIMITED)
    val history = dataStore.data.map { it[key].orEmpty() }.distinctUntilChanged()
        .map(::decode).flowOn(Dispatchers.IO)

    private sealed interface Command {
        data class Save(val id: String, val progress: WatchProgress, val ended: Boolean) : Command
        data class Read(val id: String, val result: CompletableDeferred<Long>) : Command
    }

    init {
        scope.launch {
            for (command in commands) {
                try {
                    when (command) {
                        is Command.Save -> dataStore.edit { prefs ->
                            val old = decode(prefs[key].orEmpty())
                            val next = updateWatchHistory(old, command.id, command.progress, command.ended)
                            if (next != old) prefs[key] = encode(next)
                        }
                        is Command.Read -> command.result.complete(history.first()[command.id]?.positionMs ?: 0L)
                    }
                } catch (error: Exception) {
                    Log.w("FPLAYER_HISTORY", "Watch history could not be saved/read", error)
                    if (command is Command.Read) command.result.complete(0L)
                }
            }
        }
    }

    fun record(id: String, progress: WatchProgress, ended: Boolean = false) {
        if (progress.positionMs >= 5_000 || ended) commands.trySend(Command.Save(id, progress, ended))
    }

    suspend fun resumePosition(id: String): Long {
        val result = CompletableDeferred<Long>()
        commands.send(Command.Read(id, result))
        return result.await()
    }

    private fun decode(raw: String): Map<String, WatchProgress> = runCatching {
        val root = JSONObject(raw.ifBlank { "{}" })
        root.keys().asSequence().mapNotNull { id ->
            val entry = root.optJSONObject(id) ?: return@mapNotNull null
            id to WatchProgress(entry.optLong("position"), entry.optLong("duration"), entry.optLong("updated"))
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun encode(history: Map<String, WatchProgress>): String = JSONObject().apply {
        history.forEach { (id, progress) ->
            put(id, JSONObject().put("position", progress.positionMs).put("duration", progress.durationMs)
                .put("updated", progress.updatedAtMs))
        }
    }.toString()
}
