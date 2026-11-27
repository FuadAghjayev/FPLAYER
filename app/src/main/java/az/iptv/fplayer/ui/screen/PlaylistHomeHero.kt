package az.iptv.fplayer.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import az.iptv.fplayer.R
import az.iptv.fplayer.data.preferences.PlaylistProfile
import az.iptv.fplayer.ui.text.AppTexts
import az.iptv.fplayer.ui.theme.Accent

@Composable
internal fun PlaylistHomeHero(
    texts: AppTexts,
    activePlaylist: PlaylistProfile?,
    playlistCount: Int,
    isLoading: Boolean,
    onWatch: () -> Unit,
    onAdd: () -> Unit
) {
    val accent = Accent
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(texts.home, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text(texts.homeHint, color = Color(0xFF9CA7B6), fontSize = 12.sp)
            }
            if (playlistCount > 0) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = playlistCount.toString().padStart(2, '0'),
                        color = accent,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.Light
                    )
                    Text(texts.playlists, color = Color(0xFF9CA7B6), fontSize = 9.sp)
                }
            }
        }

        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(listOf(Color(0xFF252A35), Color(0xFF161D28), Color(0xFF101722)))
                )
                .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(24.dp))
        ) {
            val wide = maxWidth >= 560.dp
            Canvas(Modifier.matchParentSize()) {
                val center = Offset(size.width * 0.88f, size.height * 0.48f)
                for (i in 1..4) {
                    drawCircle(
                        color = accent.copy(alpha = 0.035f + i * 0.007f),
                        radius = size.height * (0.22f + i * 0.22f),
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(if (wide) 28.dp else 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = texts.yourSpace,
                        color = accent,
                        fontSize = 9.sp,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = activePlaylist?.name ?: texts.homeTitle,
                        color = Color(0xFFF7F8FA),
                        fontSize = if (wide) 32.sp else 27.sp,
                        lineHeight = if (wide) 38.sp else 33.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activePlaylist != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF91DCAF)))
                            Text(texts.readyToWatch, color = Color(0xFFB8C5D3), fontSize = 12.sp)
                        }
                    } else {
                        Text(
                            texts.homeSubtitle,
                            color = Color(0xFFB8C5D3),
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroAction(
                            label = if (isLoading) texts.loading else if (activePlaylist != null) texts.watch else texts.addPlaylist,
                            glyph = if (activePlaylist != null) "▶" else "+",
                            enabled = !isLoading,
                            onClick = if (activePlaylist != null) onWatch else onAdd
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (label in listOf(texts.live, texts.movies, texts.series)) {
                            Text(
                                label.uppercase(),
                                color = Color(0xFF91A0B3),
                                fontSize = 8.sp,
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                if (wide) {
                    Box(Modifier.width(150.dp).height(180.dp), contentAlignment = Alignment.Center) {
                        Image(
                            painterResource(R.drawable.ic_fplayer_logo),
                            contentDescription = null,
                            modifier = Modifier.size(116.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroAction(label: String, glyph: String, enabled: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = Accent
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) Color.White else accent.copy(alpha = if (enabled) 1f else 0.35f))
            .border(2.dp, if (focused) accent else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Text(glyph, color = Color(0xFF101722), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color(0xFF101722), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
