package az.iptv.fplayer.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import az.iptv.fplayer.data.model.Channel
import az.iptv.fplayer.data.model.ChannelContentType
import az.iptv.fplayer.data.model.ProgramInfo
import az.iptv.fplayer.player.MediaTracks
import az.iptv.fplayer.player.PlaybackState
import az.iptv.fplayer.player.VideoInfo
import az.iptv.fplayer.ui.theme.Accent
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Fixed-size, bottom-left infobar. EPG and decoder updates never add rows. */
@Composable
fun ChannelInfoOsd(
    visible: Boolean,
    channel: Channel?,
    videoInfo: VideoInfo,
    mediaTracks: MediaTracks = MediaTracks(),
    programInfo: ProgramInfo? = null,
    playbackState: PlaybackState,
    channelIndex: Int,
    totalChannels: Int,
    allChannelsLabel: String = "All channels",
    programLabel: String = "Program",
    audioLabel: String = "Audio",
    subtitlesLabel: String = "Subtitles",
    subtitlesOffLabel: String = "Off",
    liveLabel: String = "LIVE",
    playingLabel: String = "PLAY",
    pausedLabel: String = "PAUSE",
    bufferingLabel: String = "SYNC",
    offlineLabel: String = "OFF",
    showFps: Boolean = true,
    focusedTrackOption: Int = -1,
    compactMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible && channel != null,
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(200)),
        modifier = modifier
    ) {
        channel ?: return@AnimatedVisibility
        val nowMs by produceState(initialValue = System.currentTimeMillis()) {
            while (true) {
                delay(5_000)
                value = System.currentTimeMillis()
            }
        }
        val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
        val status = when (playbackState) {
            PlaybackState.Playing -> if (channel.contentType == ChannelContentType.TV) liveLabel else playingLabel
            PlaybackState.Paused -> pausedLabel
            PlaybackState.Buffering -> bufferingLabel
            else -> offlineLabel
        }
        val audio = mediaTracks.audioTracks.firstOrNull { it.selected }
            ?: mediaTracks.audioTracks.firstOrNull()
        val subtitle = if (mediaTracks.subtitlesEnabled) {
            mediaTracks.subtitleTracks.firstOrNull { it.selected }
                ?: mediaTracks.subtitleTracks.firstOrNull()
        } else null
        val resolution = if (videoInfo.width > 0 && videoInfo.height > 0) {
            "${videoInfo.width}×${videoInfo.height}"
        } else videoInfo.label
        val fps = videoInfo.frameRate.takeIf { it > 0f } ?: channel.frameRate
        val technical = listOfNotNull(
            resolution.takeIf { it.isNotBlank() },
            if (showFps && fps > 0f) "${fps.roundToInt()} FPS" else null
        ).joinToString(" · ")
        val progress = programInfo?.progress(nowMs / 1000L)

        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
            val margin = if (maxWidth < 500.dp) 12.dp else 24.dp
            val cardWidth = (if (compactMode) 380.dp else 460.dp)
                .coerceAtMost((maxWidth - margin * 2).coerceAtLeast(0.dp))
            Column(
                modifier = Modifier
                    .padding(start = margin, bottom = margin)
                    .width(cardWidth)
                    .height(if (compactMode) 92.dp else 104.dp)
                    .testTag("channel-info-card")
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChannelLogo(channel.logoUrl, size = 28, borderColor = Color.Transparent)
                    Text(
                        text = channelIndex.coerceAtLeast(0).toString().padStart(2, '0'),
                        color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = channel.name,
                        color = Color.White, fontSize = if (compactMode) 15.sp else 17.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = status, color = if (playbackState is PlaybackState.Playing) Accent else Color(0xFFB5BDC7),
                        fontSize = 9.sp, maxLines = 1, modifier = Modifier.width(48.dp),
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(clockFormat.format(Date(nowMs)), color = Color(0xFFD5DAE0), fontSize = 11.sp)
                }
                // This line is reserved before EPG arrives; long titles always ellipsize.
                Row(
                    modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = programInfo?.title?.takeIf { it.isNotBlank() }
                            ?: channel.group.ifBlank { allChannelsLabel },
                        color = Color(0xFFD5DAE0), fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    programInfo?.timeRange?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = Color(0xFF9CA5AF), fontSize = 10.sp, maxLines = 1)
                    }
                }
                Box(
                    Modifier.fillMaxWidth().height(2.dp)
                        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress ?: 0f, 0f..1f) }
                        .background(Color(0x24FFFFFF))
                ) {
                    if (progress != null && progress > 0f) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Accent))
                    }
                }
                Row(
                    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        technical, color = Color(0xFF9CA5AF), fontSize = 9.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    if (audio != null) {
                        TrackCaption(audioLabel, audio.label, focusedTrackOption == 0, Modifier.weight(1f))
                    }
                    if (mediaTracks.subtitleTracks.isNotEmpty()) {
                        TrackCaption(subtitlesLabel, subtitle?.label ?: subtitlesOffLabel, focusedTrackOption == 1, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackCaption(label: String, value: String, focused: Boolean, modifier: Modifier) {
    Text(
        text = "$label: $value", color = if (focused) Accent else Color(0xFFB5BDC7),
        fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier
    )
}

@Composable
fun RatingBadge(
    rating: Float,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onDark: Boolean = true
) {
    if (rating <= 0f) return
    val label = "IMDb " + String.format(Locale.US, "%.1f", rating)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(if (compact) 5.dp else 6.dp))
            .background(if (onDark) Color(0xFFF5C518).copy(alpha = 0.85f) else Color(0xFF14161A).copy(alpha = 0.7f))
            .border(
                1.dp,
                Color(0xFFF5C518).copy(alpha = if (onDark) 0.3f else 0.4f),
                RoundedCornerShape(if (compact) 5.dp else 6.dp)
            )
            .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 2.dp else 3.dp)
    ) {
        Text(
            text = label,
            color = if (onDark) Color(0xFF14161A) else Color(0xFFF5C518),
            fontSize = if (compact) 10.sp else 11.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}

@Composable
fun ChannelPoster(
    posterUrl: String,
    name: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.5.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (posterUrl.isNotEmpty()) {
            AsyncImage(
                model = posterUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.trim().take(1).uppercase().ifBlank { "?" },
                color = Color(0xFFEAF0F5).copy(alpha = 0.9f),
                fontSize = 20.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
fun ChannelLogo(
    logoUrl: String,
    size: Int,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color.White.copy(alpha = 0.08f),
    borderColor: Color = Color.White.copy(alpha = 0.2f),
    placeholderColor: Color = Color(0xFFEAF0F5)
) {
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 7).dp))
            .background(backgroundColor)
            .border(1.5.dp, borderColor, RoundedCornerShape((size / 7).dp)),
        contentAlignment = Alignment.Center
    ) {
        if (logoUrl.isNotEmpty()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            )
        } else {
            Text(
                text = "TV",
                color = placeholderColor.copy(alpha = 0.9f),
                fontSize = (size * 0.32f).sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}
