package az.iptv.fplayer.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import az.iptv.fplayer.data.model.Channel
import az.iptv.fplayer.data.model.ChannelContentType
import az.iptv.fplayer.data.model.ChannelGroup
import az.iptv.fplayer.data.model.ProgramInfo
import az.iptv.fplayer.data.model.XtreamConfig
import az.iptv.fplayer.data.preferences.AppPreferences
import az.iptv.fplayer.data.preferences.AppLanguage
import az.iptv.fplayer.data.preferences.AppThemeMode
import az.iptv.fplayer.data.preferences.PlaylistProfile
import az.iptv.fplayer.data.preferences.PlaylistType
import az.iptv.fplayer.data.repository.ChannelRepository
import az.iptv.fplayer.data.repository.searchVodGroups
import az.iptv.fplayer.data.model.WatchProgress
import az.iptv.fplayer.data.model.watchHistoryKey
import az.iptv.fplayer.FPlayerApp
import az.iptv.fplayer.player.PlaybackProgress
import az.iptv.fplayer.player.AudioDecoderMode
import az.iptv.fplayer.player.PlaybackSettings
import az.iptv.fplayer.player.PlaybackState
import az.iptv.fplayer.player.PlayerType
import az.iptv.fplayer.player.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Yuxarı/aşağı zapın və OSD nömrəsinin istifadə etdiyi siyahı.
 *
 * Bələdçidə başqa kateqoriyaya baxıb kanal seçmədən çıxanda `visibleChannels`
 * həmin kateqoriyanı göstərir və cari kanal orada olmur; əvvəllər zap bu halda
 * yad kateqoriyanın ilk kanalına tullanırdı. İndi seçilmiş siyahı cari kanalı
 * ehtiva edirsə o, əks halda cari kanalın öz kateqoriyası istifadə olunur.
 */
fun resolveZapChannels(
    current: Channel?,
    visibleChannels: List<Channel>,
    groups: List<ChannelGroup>
): List<Channel> {
    val key = current?.stableKey ?: return visibleChannels
    if (visibleChannels.any { it.stableKey == key }) return visibleChannels
    fun ChannelGroup.hasCurrent() = channels.any { it.stableKey == key }
    return groups.firstOrNull { it.name == current.group && it.hasCurrent() }?.channels
        ?: groups.firstOrNull { it.hasCurrent() }?.channels
        ?: visibleChannels
}

private fun parseAudioDecoderMode(saved: String): AudioDecoderMode = when (saved) {
    "HARDWARE" -> AudioDecoderMode.HARDWARE
    "SOFTWARE" -> AudioDecoderMode.SOFTWARE
    else -> AudioDecoderMode.AUTO
}

sealed class LoadState {
    data object Idle : LoadState()
    data object Loading : LoadState()
    data class Success(val count: Int, val fromCache: Boolean = false) : LoadState()
    data class Error(val message: String) : LoadState()
}

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ChannelRepository(app)
    val prefs = AppPreferences(app)
    private val watchStore = (app as FPlayerApp).watchHistory
    val watchHistory = watchStore.history.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    suspend fun resumePosition(playlistId: String, channel: Channel): Long =
        if (channel.contentType == ChannelContentType.TV || channel.seriesId != null) 0L
        else watchStore.resumePosition(watchHistoryKey(playlistId, channel))

    fun recordWatchProgress(playlistId: String, channel: Channel, progress: PlaybackProgress, ended: Boolean = false) {
        if (channel.contentType == ChannelContentType.TV || channel.seriesId != null) return
        watchStore.record(watchHistoryKey(playlistId, channel),
            WatchProgress(progress.positionMs, progress.durationMs, System.currentTimeMillis()), ended)
    }

    val playlists: StateFlow<List<PlaylistProfile>> = prefs.playlists
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val activePlaylist: StateFlow<PlaylistProfile?> = prefs.activePlaylist
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val appLanguage: StateFlow<String> = prefs.language
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppLanguage.AZ.name)
    val appThemeMode: StateFlow<String> = prefs.themeMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppThemeMode.CLASSIC.name)
    val favoriteChannelKeys: StateFlow<Set<String>> = prefs.favoriteChannelKeys
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _groups = MutableStateFlow<List<ChannelGroup>>(emptyList())
    private val _selectedContentType = MutableStateFlow(ChannelContentType.TV)
    val selectedContentType: StateFlow<ChannelContentType> = _selectedContentType

    val availableContentTypes: StateFlow<List<ChannelContentType>> = _groups.map { groups ->
        val present = groups
            .flatMap { group -> group.channels.map { it.contentType } }
            .toSet()
        contentTypeOrder.filter { it in present }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, listOf(ChannelContentType.TV))

    val groups: StateFlow<List<ChannelGroup>> = combine(
        _groups,
        _selectedContentType,
        favoriteChannelKeys
    ) { groups, contentType, favorites ->
        val filteredGroups = groups.mapNotNull { group ->
            val channels = group.channels
                .filter { it.contentType == contentType }
                .markFavorites(favorites)
            if (channels.isEmpty()) null else group.copy(channels = channels)
        }
        val favoriteChannels = filteredGroups
            .flatMap { it.channels }
            .distinctBy { it.stableKey }
            .filter { it.stableKey in favorites }
        if (favoriteChannels.isEmpty()) filteredGroups
        else listOf(ChannelGroup(FAVORITE_GROUP_NAME, favoriteChannels)) + filteredGroups
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _vodQuery = MutableStateFlow("")
    val vodQuery: StateFlow<String> = _vodQuery
    private val _selectedSeries = MutableStateFlow<Channel?>(null)
    val selectedSeries: StateFlow<Channel?> = _selectedSeries
    private val _seriesEpisodes = MutableStateFlow<List<Channel>>(emptyList())
    private val _seriesLoadState = MutableStateFlow<LoadState>(LoadState.Idle)
    val seriesLoadState: StateFlow<LoadState> = _seriesLoadState
    private var seriesJob: Job? = null
    private var catalogQuery = ""
    private val episodeCache = linkedMapOf<String, List<Channel>>()

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val vodRows: StateFlow<List<ChannelGroup>> = combine(
        groups, _vodQuery.debounce(180), _selectedSeries, _seriesEpisodes
    ) { catalog, query, series, episodes ->
        val rows = if (series == null) catalog else episodes.groupBy { episode ->
            SEASON_EPISODE_REGEX.find(episode.name)?.value?.substringBefore('E') ?: series.name
        }.map { (season, channels) -> ChannelGroup(season, channels) }
        searchVodGroups(rows, query)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setVodQuery(query: String) { _vodQuery.value = query }

    fun openSeries(series: Channel) {
        val profile = activePlaylist.value ?: return
        if (series.seriesId == null || profile.type != PlaylistType.XTREAM) return
        seriesJob?.cancel()
        catalogQuery = _vodQuery.value
        _vodQuery.value = ""
        _selectedSeries.value = series
        val cached = episodeCache[series.stableKey]
        _seriesEpisodes.value = cached.orEmpty()
        _seriesLoadState.value = if (cached != null) LoadState.Success(cached.size) else LoadState.Loading
        if (cached != null) return
        seriesJob = viewModelScope.launch {
            repo.loadSeriesEpisodes(xtreamConfig(profile.xtreamServer, profile.xtreamUser, profile.xtreamPass), series)
                .onSuccess { episodes ->
                    episodeCache[series.stableKey] = episodes
                    while (episodeCache.size > 10) episodeCache.remove(episodeCache.keys.first())
                    _seriesEpisodes.value = episodes
                    _seriesLoadState.value = LoadState.Success(episodes.size)
                }
                .onFailure { _seriesLoadState.value = LoadState.Error(it.message ?: "Error") }
        }
    }

    fun closeSeries() {
        seriesJob?.cancel()
        if (_selectedSeries.value != null) _vodQuery.value = catalogQuery
        _selectedSeries.value = null
        _seriesEpisodes.value = emptyList()
        _seriesLoadState.value = LoadState.Idle
    }

    private val _selectedGroup = MutableStateFlow<String?>(null)
    val selectedGroup: StateFlow<String?> = _selectedGroup
    private val _selectedGroups = MutableStateFlow<Set<String>>(emptySet())
    val selectedGroups: StateFlow<Set<String>> = _selectedGroups

    private val _currentChannel = MutableStateFlow<Channel?>(null)
    val currentChannel: StateFlow<Channel?> = _currentChannel

    // Kanal yenidən seçiləndə (eyni kanal olsa belə) oynatmanı yenidən başlatmaq üçün
    private val _playRequestNonce = MutableStateFlow(0)
    val playRequestNonce: StateFlow<Int> = _playRequestNonce

    private val _recentChannels = MutableStateFlow<List<Channel>>(emptyList())
    val recentChannels: StateFlow<List<Channel>> = _recentChannels

    private val _playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    val playbackState: StateFlow<PlaybackState> = _playbackState

    private val _videoInfo = MutableStateFlow(VideoInfo())
    val videoInfo: StateFlow<VideoInfo> = _videoInfo

    private val _currentProgram = MutableStateFlow<ProgramInfo?>(null)
    val currentProgram: StateFlow<ProgramInfo?> = _currentProgram

    // Kanal siyahısında hər kanal üçün EPG önbelleği (stableKey -> proqram)
    private val _channelPrograms = MutableStateFlow<Map<String, ProgramInfo>>(emptyMap())
    val channelPrograms: StateFlow<Map<String, ProgramInfo>> = _channelPrograms
    private val programFetchTimes = linkedMapOf<String, Long>()
    private val programFetchJobs = mutableMapOf<String, Job>()
    private val programFetchSemaphore = Semaphore(2)

    private val _sidebarVisible = MutableStateFlow(false)
    val sidebarVisible: StateFlow<Boolean> = _sidebarVisible

    private val _osdVisible = MutableStateFlow(false)
    val osdVisible: StateFlow<Boolean> = _osdVisible

    private val _loadState = MutableStateFlow<LoadState>(LoadState.Idle)
    val loadState: StateFlow<LoadState> = _loadState

    private val _playerType = MutableStateFlow(PlayerType.EXOPLAYER)
    val playerType: StateFlow<PlayerType> = _playerType

    private val _audioDecoderMode = MutableStateFlow(AudioDecoderMode.AUTO)
    val audioDecoderMode: StateFlow<AudioDecoderMode> = _audioDecoderMode

    val showFps: StateFlow<Boolean> = prefs.showFps
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val compactChannelInfo: StateFlow<Boolean> = prefs.compactChannelInfo
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Yalnız yadda saxlanmış dəyərlərdən qurulur: ilk emissiya artıq real ayarlardır.
    // null — ayarlar hələ oxunmayıb. Əvvəllər ilk kadrda standart ayarlarla mühərrik
    // qurulur, bir an sonra real ayarlar gələndə ExoPlayer və səth yenidən yaradılırdı.
    val loadedPlaybackSettings: StateFlow<PlaybackSettings?> = combine(
        prefs.audioDecoderMode.map(::parseAudioDecoderMode),
        prefs.frameRateMatching,
        prefs.rawAudioConvert,
        prefs.tunneledPlayback,
        prefs.fix1080i
    ) { audio, frameRate, rawAudio, tunneled, fix1080i ->
        PlaybackSettings(
            audioMode = audio,
            frameRateMatching = frameRate,
            rawAudioConvert = rawAudio,
            tunneledPlayback = tunneled,
            fix1080i = fix1080i
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val playbackSettings: StateFlow<PlaybackSettings> = loadedPlaybackSettings
        .map { it ?: PlaybackSettings() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackSettings())

    private var playlistLoadJob: Job? = null
    private var epgJob: Job? = null
    private val maxRecentChannels = 10

    val visibleChannels: StateFlow<List<Channel>> = combine(
        groups,
        _selectedGroup,
        _selectedGroups
    ) { groups, group, selectedGroups ->
        when {
            selectedGroups.isNotEmpty() -> groups
                .filter { it.name in selectedGroups }
                .flatMap { it.channels }
                .distinctBy { it.stableKey }
            // Favorilər qrupu siyahının başına əlavə olunduğu üçün eyni kanal iki dəfə
            // düşə bilər; təkrarlar qalsa, yuxarı/aşağı zap sırası pozulur
            group == null -> groups.flatMap { it.channels }.distinctBy { it.stableKey }
            else -> groups.find { it.name == group }?.channels ?: emptyList()
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allChannels: StateFlow<List<Channel>> = combine(
        _groups,
        favoriteChannelKeys
    ) { groups, favorites ->
        groups.flatMap { it.channels }.markFavorites(favorites)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            prefs.playerType.collect { saved ->
                _playerType.value = PlayerType.EXOPLAYER
                if (saved != PlayerType.EXOPLAYER.name) {
                    prefs.setPlayerType(PlayerType.EXOPLAYER.name)
                }
            }
        }
        viewModelScope.launch {
            prefs.audioDecoderMode.collect { saved ->
                _audioDecoderMode.value = parseAudioDecoderMode(saved)
            }
        }
    }

    fun autoLoadSavedPlaylist() {
        if (_groups.value.isNotEmpty()) return
        playlistLoadJob?.cancel()
        playlistLoadJob = viewModelScope.launch {
            val profile = prefs.activePlaylist.first() ?: return@launch
            val lastChannelKey = prefs.lastChannelId.first()
            loadPlaylist(profile, preferredChannelKey = lastChannelKey, restoreCategory = true)
        }
    }

    // Bug fix #3: AddPlaylistScreen-ə girəndə loadState sıfırla
    fun resetForPlaylistEdit() {
        _loadState.value = LoadState.Idle
    }

    fun loadM3u(url: String) {
        playlistLoadJob?.cancel()
        playlistLoadJob = viewModelScope.launch {
            prefs.saveM3u(url)
            prefs.activePlaylist.first()?.let { loadPlaylist(it, revealSidebar = true, preferNetwork = true) }
        }
    }

    fun loadXtream(server: String, username: String, password: String) {
        playlistLoadJob?.cancel()
        playlistLoadJob = viewModelScope.launch {
            prefs.saveXtream(server, username, password)
            prefs.activePlaylist.first()?.let { loadPlaylist(it, revealSidebar = true, preferNetwork = true) }
        }
    }

    fun savePlaylistAndLoad(profile: PlaylistProfile) {
        playlistLoadJob?.cancel()
        playlistLoadJob = viewModelScope.launch {
            prefs.savePlaylist(profile)
            loadPlaylist(profile, revealSidebar = true, preferNetwork = true)
        }
    }

    fun switchPlaylist(profile: PlaylistProfile) {
        playlistLoadJob?.cancel()
        playlistLoadJob = viewModelScope.launch {
            prefs.activatePlaylist(profile.id)
            _selectedGroup.value = null
            _selectedGroups.value = emptySet()
            _currentChannel.value = null
            _currentProgram.value = null
            clearProgramCache()
            loadPlaylist(profile, revealSidebar = true)
        }
    }

    fun deletePlaylist(profile: PlaylistProfile) {
        playlistLoadJob?.cancel()
        playlistLoadJob = viewModelScope.launch {
            val wasActive = activePlaylist.value?.id == profile.id
            prefs.deletePlaylist(profile.id)
            if (!wasActive) return@launch

            _groups.value = emptyList()
            _selectedGroup.value = null
            _selectedGroups.value = emptySet()
            _currentChannel.value = null
            _currentProgram.value = null
            clearProgramCache()
            _recentChannels.value = emptyList()
            _selectedContentType.value = ChannelContentType.TV
            val nextProfile = prefs.activePlaylist.first()
            if (nextProfile != null) {
                loadPlaylist(nextProfile, revealSidebar = true)
            } else {
                _loadState.value = LoadState.Idle
                _sidebarVisible.value = false
                _osdVisible.value = false
            }
        }
    }

    fun refreshPlaylist(revealSidebar: Boolean = _sidebarVisible.value) {
        playlistLoadJob?.cancel()
        playlistLoadJob = viewModelScope.launch {
            val currentKey = _currentChannel.value?.stableKey ?: prefs.lastChannelId.first()
            prefs.activePlaylist.first()?.let {
                loadPlaylist(
                    profile = it,
                    preferredChannelKey = currentKey,
                    revealSidebar = revealSidebar,
                    preferNetwork = true
                )
            }
        }
    }

    private suspend fun loadPlaylist(
        profile: PlaylistProfile,
        preferredChannelKey: String? = null,
        revealSidebar: Boolean = false,
        preferNetwork: Boolean = false,
        restoreCategory: Boolean = false
    ) {
        when (profile.type) {
            PlaylistType.M3U -> {
                if (profile.m3uUrl.isBlank()) return
                if (!preferNetwork) {
                    repo.loadCachedM3u(profile.m3uUrl)
                        .onSuccess {
                            onGroupsLoaded(it, fromCache = true, preferredChannelKey, revealSidebar, restoreCategory)
                            return
                        }
                }
                loadM3uFromNetwork(profile.m3uUrl, preferredChannelKey, revealSidebar, restoreCategory)
            }
            PlaylistType.XTREAM -> {
                if (profile.xtreamServer.isBlank() || profile.xtreamUser.isBlank()) return
                val config = xtreamConfig(profile.xtreamServer, profile.xtreamUser, profile.xtreamPass)
                if (!preferNetwork) {
                    repo.loadCachedXtream(config)
                        .onSuccess {
                            onGroupsLoaded(it, fromCache = true, preferredChannelKey, revealSidebar, restoreCategory)
                            return
                        }
                }
                loadXtreamFromNetwork(config, preferredChannelKey, revealSidebar, restoreCategory)
            }
        }
    }

    private suspend fun loadM3uFromNetwork(
        url: String,
        preferredChannelKey: String? = null,
        revealSidebar: Boolean = false,
        restoreCategory: Boolean = false
    ) {
        _loadState.value = LoadState.Loading
        val result = repo.loadM3u(url)
        result.onSuccess {
            onGroupsLoaded(
                groups = it,
                fromCache = false,
                preferredChannelKey = preferredChannelKey,
                revealSidebar = revealSidebar,
                restoreCategory = restoreCategory
            )
            return
        }

        val networkError = result.exceptionOrNull()
        repo.loadCachedM3u(url)
            .onSuccess {
                onGroupsLoaded(
                    groups = it,
                    fromCache = true,
                    preferredChannelKey = preferredChannelKey,
                    revealSidebar = revealSidebar,
                    restoreCategory = restoreCategory
                )
            }
            .onFailure {
                _loadState.value = LoadState.Error(networkError?.message ?: "Xeta bas verdi")
            }
    }

    private suspend fun loadXtreamFromNetwork(
        config: XtreamConfig,
        preferredChannelKey: String? = null,
        revealSidebar: Boolean = false,
        restoreCategory: Boolean = false
    ) {
        _loadState.value = LoadState.Loading
        repo.loadXtream(config)
            .onSuccess {
                onGroupsLoaded(
                    groups = it,
                    fromCache = false,
                    preferredChannelKey = preferredChannelKey,
                    revealSidebar = revealSidebar,
                    restoreCategory = restoreCategory
                )
            }
            .onFailure { networkError ->
                repo.loadCachedXtream(config)
                    .onSuccess {
                        onGroupsLoaded(it, fromCache = true, preferredChannelKey, revealSidebar, restoreCategory)
                    }
                    .onFailure { _loadState.value = LoadState.Error(networkError.message ?: "Xəta baş verdi") }
            }
    }

    private fun onGroupsLoaded(
        groups: List<ChannelGroup>,
        fromCache: Boolean,
        preferredChannelKey: String? = null,
        revealSidebar: Boolean = false,
        restoreCategory: Boolean = false
    ) {
        _groups.value = groups
        _loadState.value = LoadState.Success(groups.sumOf { it.channels.size }, fromCache)

        val channels = groups.flatMap { it.channels }.markFavorites(favoriteChannelKeys.value)
        val currentKey = _currentChannel.value?.stableKey
        _currentChannel.value = channels.firstOrNull { it.stableKey == currentKey && it.isPlayable() }
            ?: channels.firstOrNull { it.stableKey == preferredChannelKey && it.isPlayable() }
            ?: preferredContentTypeChannels(groups).markFavorites(favoriteChannelKeys.value).firstOrNull { it.isPlayable() }
            ?: channels.firstOrNull { it.isPlayable() }

        _currentChannel.value?.let { selected ->
            _selectedContentType.value = selected.contentType
            loadCurrentProgram(selected)
        }

        val filteredGroups = groupsForSelectedContent()
        if (_selectedGroup.value != null && filteredGroups.none { it.name == _selectedGroup.value }) {
            _selectedGroup.value = null
        }
        val validGroupNames = filteredGroups.map { it.name }.toSet()
        _selectedGroups.value = _selectedGroups.value.filterTo(mutableSetOf()) { it in validGroupNames }

        val channelsByKey = channels.associateBy { it.stableKey }
        _recentChannels.value = _recentChannels.value.mapNotNull { channelsByKey[it.stableKey] }
        _currentChannel.value?.let(::rememberRecentChannel)
        // Açılışda son kanalın kateqoriyası bərpa olunur ki, yuxarı/aşağı zap başqa kateqoriyaya keçməsin
        _currentChannel.value?.group?.takeIf { it.isNotBlank() && (revealSidebar || restoreCategory) }?.let { channelGroup ->
            if (groups.any { it.name == channelGroup }) {
                _selectedGroup.value = channelGroup
                _selectedGroups.value = setOf(channelGroup)
            }
        }
        _sidebarVisible.value = revealSidebar
    }

    private fun xtreamConfig(server: String, username: String, password: String): XtreamConfig {
        return XtreamConfig(
            serverUrl = if (server.startsWith("http")) server else "http://$server",
            username = username,
            password = password
        )
    }

    private var osdJob: Job? = null
    private var lastChannelSaveJob: Job? = null

    fun selectChannel(channel: Channel) {
        if (!channel.isPlayable()) return
        cancelProgramPrefetch()
        Log.d(
            PLAYER_LOG_TAG,
            "selectChannel name=${channel.name} group=${channel.group} type=${channel.contentType} " +
                "id=${channel.id} adult=${channel.isAdult} url=${channel.url.redactForPlaybackLog()}"
        )
        _selectedContentType.value = channel.contentType
        _currentChannel.value = channel
        // Əvvəlki kanaldan qalan "oynayır"/"xəta" vəziyyəti yeni cəhdə qarışmasın
        _playbackState.value = PlaybackState.Buffering
        _videoInfo.value = VideoInfo()
        _playRequestNonce.value += 1
        // Ardıcıl zapda hər basışda EPG sorğusu göndərilmir: yayım bağlantısı ilə eyni
        // serverə yarışır və açılışı ləngidir. Kanal üzərində dayananda yüklənir.
        loadCurrentProgram(channel, debounceMs = EPG_ZAP_DEBOUNCE_MS)
        rememberRecentChannel(channel)
        _sidebarVisible.value = false
        _osdVisible.value = true
        // DataStore-a hər yazı bütün ayar axınlarını (pleylist JSON-u daxil) yenidən
        // işlədir; ona görə son kanal yalnız zap sakitləşəndən sonra yazılır.
        lastChannelSaveJob?.cancel()
        lastChannelSaveJob = viewModelScope.launch {
            delay(LAST_CHANNEL_SAVE_DELAY_MS)
            prefs.setLastChannelId(channel.stableKey)
        }
        osdJob?.cancel()
        osdJob = viewModelScope.launch {
            delay(5000)
            _osdVisible.value = false
        }
    }

    fun selectGroup(group: String?) {
        _selectedGroup.value = group
        _selectedGroups.value = group?.let { setOf(it) } ?: emptySet()
    }

    fun toggleSelectedGroup(group: String) {
        val next = _selectedGroups.value.toMutableSet().apply {
            if (!add(group)) remove(group)
        }
        _selectedGroups.value = next
        _selectedGroup.value = when {
            next.isEmpty() -> null
            group in next -> group
            else -> next.first()
        }
    }

    fun selectContentType(contentType: ChannelContentType) {
        if (_selectedContentType.value == contentType) return
        _selectedContentType.value = contentType
        _selectedGroup.value = null
        _selectedGroups.value = emptySet()
        val channels = groupsForSelectedContent(contentType).flatMap { it.channels }
        channels.firstOrNull { it.isPlayable() }?.let { channel ->
            _currentChannel.value = channel
            loadCurrentProgram(channel)
            rememberRecentChannel(channel)
            viewModelScope.launch { prefs.setLastChannelId(channel.stableKey) }
        }
    }

    // Netflix üslubu: kino/serial bölməsinə keçəndə heç bir kanal avtomatik başlamır
    fun browseContentType(contentType: ChannelContentType) {
        _selectedContentType.value = contentType
        _selectedGroup.value = null
        _selectedGroups.value = emptySet()
    }

    // VOD kataloqundan çıxanda seçilmiş tip hazırda oxudulan kanala qaytarılır
    fun syncContentTypeToCurrent() {
        _currentChannel.value?.let { _selectedContentType.value = it.contentType }
    }

    fun setShowFps(enabled: Boolean) = viewModelScope.launch { prefs.setShowFps(enabled) }
    fun setCompactChannelInfo(enabled: Boolean) = viewModelScope.launch { prefs.setCompactChannelInfo(enabled) }
    fun setFrameRateMatching(enabled: Boolean) = viewModelScope.launch { prefs.setFrameRateMatching(enabled) }
    fun setRawAudioConvert(enabled: Boolean) = viewModelScope.launch { prefs.setRawAudioConvert(enabled) }
    fun setTunneledPlayback(enabled: Boolean) = viewModelScope.launch { prefs.setTunneledPlayback(enabled) }
    fun setFix1080i(enabled: Boolean) = viewModelScope.launch { prefs.setFix1080i(enabled) }
    fun toggleSidebar() { if (_sidebarVisible.value) hideSidebar() else showSidebar() }
    fun showSidebar() {
        hideOsd()
        _sidebarVisible.value = true
    }
    fun hideSidebar() {
        _sidebarVisible.value = false
        cancelProgramPrefetch()
    }

    fun showOsd() {
        _osdVisible.value = true
        osdJob?.cancel()
        osdJob = viewModelScope.launch {
            delay(5000)
            _osdVisible.value = false
        }
    }

    fun hideOsd() {
        osdJob?.cancel()
        _osdVisible.value = false
    }

    private fun loadCurrentProgram(channel: Channel, debounceMs: Long = 0L) {
        epgJob?.cancel()
        val channelKey = channel.stableKey
        // Bələdçidə artıq yüklənmiş və hələ bitməmiş proqram varsa, dərhal göstərilir
        // və şəbəkə sorğusuna ehtiyac qalmır
        val cached = _channelPrograms.value[channelKey]?.takeIf { it.isStillRunning() }
        _currentProgram.value = cached
        if (cached != null) return

        val profile = activePlaylist.value ?: return
        if (profile.type != PlaylistType.XTREAM || channel.contentType != ChannelContentType.TV) return
        val streamId = channel.id.toIntOrNull() ?: return
        val config = xtreamConfig(profile.xtreamServer, profile.xtreamUser, profile.xtreamPass)

        epgJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            repo.loadXtreamProgram(config, streamId)
                .onSuccess { program ->
                    cacheProgram(channelKey, program)
                    if (_currentChannel.value?.stableKey == channelKey) {
                        _currentProgram.value = program
                    }
                }
        }
    }

    private fun ProgramInfo.isStillRunning(nowSeconds: Long = System.currentTimeMillis() / 1000L): Boolean =
        endEpochSeconds > nowSeconds && (startEpochSeconds <= 0L || startEpochSeconds <= nowSeconds)

    private fun clearProgramCache() {
        closeSeries()
        episodeCache.clear()
        epgJob?.cancel()
        cancelProgramPrefetch()
        _channelPrograms.value = emptyMap()
        programFetchTimes.clear()
    }

    private fun cancelProgramPrefetch() {
        programFetchJobs.values.toList().forEach { it.cancel() }
        programFetchJobs.clear()
    }

    private fun cacheProgram(key: String, program: ProgramInfo?) {
        programFetchTimes.remove(key)
        programFetchTimes[key] = System.currentTimeMillis()
        while (programFetchTimes.size > MAX_PROGRAM_CACHE_ENTRIES) {
            programFetchTimes.remove(programFetchTimes.keys.first())
        }
        val programs = LinkedHashMap(_channelPrograms.value)
        programs.remove(key)
        if (program != null) programs[key] = program
        while (programs.size > MAX_PROGRAM_CACHE_ENTRIES) programs.remove(programs.keys.first())
        _channelPrograms.value = programs
    }

    // Siyahıda görünən kanallar üçün EPG-ni arxa planda yükləyir (yalnız Xtream + TV)
    fun prefetchPrograms(channels: List<Channel>) {
        val profile = activePlaylist.value ?: return
        if (profile.type != PlaylistType.XTREAM) return
        val config = xtreamConfig(profile.xtreamServer, profile.xtreamUser, profile.xtreamPass)
        val requestedKeys = channels.mapTo(mutableSetOf()) { it.stableKey }
        // A moving guide window owns at most one small batch; discard obsolete queued HTTP calls.
        programFetchJobs.keys.toList().filterNot { it in requestedKeys }.forEach { key ->
            programFetchJobs.remove(key)?.cancel()
        }
        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000L
        val targets = channels.asSequence()
            .distinctBy { it.stableKey }
            .filter { it.contentType == ChannelContentType.TV }
            .filter { it.id.toIntOrNull() != null }
            .filter { channel ->
                val key = channel.stableKey
                if (key in programFetchJobs) return@filter false
                val cached = _channelPrograms.value[key]
                val fresh = if (cached != null && cached.endEpochSeconds > 0L) {
                    cached.endEpochSeconds > nowSec
                } else {
                    nowMs - (programFetchTimes[key] ?: 0L) < PROGRAM_CACHE_TTL_MS
                }
                !fresh
            }
            .take(24)
            .toList()
        if (targets.isEmpty()) return
        targets.forEach { channel ->
            val key = channel.stableKey
            val streamId = channel.id.toIntOrNull() ?: return@forEach
            programFetchJobs[key] = viewModelScope.launch {
                try {
                    programFetchSemaphore.withPermit {
                        repo.loadXtreamProgram(config, streamId)
                            .onSuccess { program ->
                                cacheProgram(key, program)
                            }
                            .onFailure { cacheProgram(key, null) }
                    }
                } finally {
                    if (programFetchJobs[key] == coroutineContext[Job]) programFetchJobs.remove(key)
                }
            }
        }
    }

    private fun rememberRecentChannel(channel: Channel) {
        _recentChannels.value = (listOf(channel) + _recentChannels.value.filterNot {
            it.stableKey == channel.stableKey
        }).take(maxRecentChannels)
    }

    fun onPlaybackStateChanged(state: PlaybackState) { _playbackState.value = state }
    fun onVideoInfoChanged(info: VideoInfo) { _videoInfo.value = info }

    fun setPlayerType(type: PlayerType) {
        if (type != PlayerType.EXOPLAYER) return
        _playerType.value = type
        viewModelScope.launch { prefs.setPlayerType(type.name) }
    }

    fun setAudioDecoderMode(mode: AudioDecoderMode) {
        _audioDecoderMode.value = mode
        viewModelScope.launch { prefs.setAudioDecoderMode(mode.name) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefs.setLanguage(language.name) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode.name) }
    }

    fun toggleFavorite(channel: Channel) {
        val nextFavorite = !channel.isFavorite
        viewModelScope.launch { prefs.setFavoriteChannel(channel.stableKey, nextFavorite) }
        if (_currentChannel.value?.stableKey == channel.stableKey) {
            _currentChannel.value = channel.copy(isFavorite = nextFavorite)
        }
        _recentChannels.value = _recentChannels.value.map {
            if (it.stableKey == channel.stableKey) it.copy(isFavorite = nextFavorite) else it
        }
    }

    fun nextChannel() = zapBy(1)

    fun prevChannel() = zapBy(-1)

    private fun zapBy(step: Int) {
        val current = _currentChannel.value
        val channels = resolveZapChannels(current, visibleChannels.value, groups.value)
        if (channels.isEmpty()) return
        val currentKey = current?.stableKey
        val idx = channels.indexOfFirst { it.stableKey == currentKey }
        val start = when {
            idx >= 0 -> idx + step
            step > 0 -> 0
            else -> channels.lastIndex
        }
        // Oynadıla bilməyən (URL-siz) kanallar atlanır. Siyahıda tək kanal qalıbsa,
        // dövrün sonunda elə cari kanal seçilir — bu, yayımı yenidən başladır.
        for (offset in channels.indices) {
            val candidate = channels[Math.floorMod(start + offset * step, channels.size)]
            if (isChannelPlayable(candidate)) {
                selectChannel(candidate)
                return
            }
        }
    }

    private fun preferredContentTypeChannels(groups: List<ChannelGroup>): List<Channel> =
        contentTypeOrder.firstNotNullOfOrNull { type ->
            groups.flatMap { group -> group.channels.filter { it.contentType == type } }
                .takeIf { it.isNotEmpty() }
        } ?: emptyList()

    private fun groupsForSelectedContent(
        contentType: ChannelContentType = _selectedContentType.value
    ): List<ChannelGroup> {
        val favorites = favoriteChannelKeys.value
        val filteredGroups = _groups.value.mapNotNull { group ->
            val channels = group.channels
                .filter { it.contentType == contentType }
                .markFavorites(favorites)
            if (channels.isEmpty()) null else group.copy(channels = channels)
        }
        val favoriteChannels = filteredGroups
            .flatMap { it.channels }
            .distinctBy { it.stableKey }
            .filter { it.stableKey in favorites }
        return if (favoriteChannels.isEmpty()) filteredGroups
        else listOf(ChannelGroup(FAVORITE_GROUP_NAME, favoriteChannels)) + filteredGroups
    }

    private fun List<Channel>.markFavorites(favorites: Set<String>): List<Channel> =
        map { channel ->
            val isFavorite = channel.stableKey in favorites
            if (channel.isFavorite == isFavorite) channel else channel.copy(isFavorite = isFavorite)
        }

    private fun Channel.isPlayable(): Boolean = isChannelPlayable(this)

    private fun isChannelPlayable(channel: Channel): Boolean {
        return channel.url.isNotBlank() && channel.seriesId == null
    }

    private fun String.redactForPlaybackLog(): String {
        val withoutCredentials = replace(Regex("(?i)(username|user|password|pass|token|auth|key)=([^&|]+)")) {
            "${it.groupValues[1]}=***"
        }
        return withoutCredentials.take(220)
    }

    companion object {
        private val SEASON_EPISODE_REGEX = Regex("\\bS\\d+E\\d+\\b")
        private const val PLAYER_LOG_TAG = "FPLAYER_PLAYBACK"
        private const val PROGRAM_CACHE_TTL_MS = 5 * 60_000L
        private const val MAX_PROGRAM_CACHE_ENTRIES = 512
        // Zap zamanı EPG sorğusu kanal üzərində bu qədər dayandıqdan sonra göndərilir
        private const val EPG_ZAP_DEBOUNCE_MS = 700L
        private const val LAST_CHANNEL_SAVE_DELAY_MS = 1_500L
        const val FAVORITE_GROUP_NAME = "Favoriler"

        private val contentTypeOrder = listOf(
            ChannelContentType.TV,
            ChannelContentType.MOVIE,
            ChannelContentType.SERIES
        )
    }
}
