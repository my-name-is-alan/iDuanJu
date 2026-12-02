package app.iduanju.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.core.hongguo.HGEpisode
import app.iduanju.core.hongguo.HGDetailBlock
import app.iduanju.core.hongguo.HGDetailTextStyle
import app.iduanju.core.hongguo.HGPlayLine
import app.iduanju.core.hongguo.HGSeriesDetail
import app.iduanju.core.hongguo.HGStream
import app.iduanju.data.DirectPlaybackStore
import app.iduanju.ui.LocalNavigate
import app.iduanju.ui.Routes
import app.iduanju.ui.components.pressClick
import app.iduanju.ui.theme.IdjThemeColors
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent

/** Ordered rich plugin detail content. Legacy plugins never enter this composable. */
@Composable
internal fun RichDetailBlocks(
    blocks: List<HGDetailBlock>,
    source: String,
    seriesId: String,
    articleTitle: String,
    articleCover: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is HGDetailBlock.Text -> {
                    val c = IdjThemeColors
                    Text(
                        block.text,
                        color = if (block.style == HGDetailTextStyle.Heading) c.text else c.secondary,
                        fontSize = if (block.style == HGDetailTextStyle.Heading) 20.sp else 15.sp,
                        lineHeight = if (block.style == HGDetailTextStyle.Heading) 27.sp else 24.sp,
                        fontWeight = if (block.style == HGDetailTextStyle.Heading) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    )
                }

                is HGDetailBlock.Image -> RichImageBlock(block.url, block.caption)
                is HGDetailBlock.Video -> RichVideoBlock(
                    key = block.id,
                    stream = block.stream,
                    poster = block.poster,
                    caption = block.caption,
                    source = source,
                    seriesId = seriesId,
                    articleTitle = articleTitle,
                    articleCover = articleCover,
                )
            }
        }
    }
}

@Composable
private fun RichImageBlock(url: String, caption: String) {
    val c = IdjThemeColors
    var aspect by remember(url) { mutableFloatStateOf(16f / 9f) }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = caption.ifEmpty { "正文图片" },
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp, max = 780.dp)
                .aspectRatio(aspect)
                .padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(c.glass)
                .border(0.6.dp, c.hairline, RoundedCornerShape(16.dp)),
            loading = { Box(Modifier.fillMaxSize().background(c.glass)) },
            error = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("图片加载失败", color = c.tertiary, fontSize = 13.sp)
                }
            },
            success = {
                SetImageAspect(painter) { if (it > 0.1f) aspect = it }
                SubcomposeAsyncImageContent()
            },
        )
        if (caption.isNotBlank()) {
            Text(
                caption,
                color = c.tertiary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun SetImageAspect(painter: Painter, update: (Float) -> Unit) {
    val size = painter.intrinsicSize
    LaunchedEffect(size) {
        if (size.width > 0f && size.height > 0f) update(size.width / size.height)
    }
}

@Composable
private fun RichVideoBlock(
    key: Int,
    stream: HGStream,
    poster: String,
    caption: String,
    source: String,
    seriesId: String,
    articleTitle: String,
    articleCover: String,
) {
    val c = IdjThemeColors
    val go = LocalNavigate.current

    fun openPlayer() {
        val title = caption.ifBlank { "$articleTitle · 正文视频" }
        val directSid = "rich:$seriesId:$key"
        val episode = HGEpisode(
            ep = 1,
            vid = "rich-$key",
            title = "正文视频",
        )
        val line = HGPlayLine("rich", "正文视频", listOf(episode))
        val detail = HGSeriesDetail(
            seriesId = directSid,
            title = title,
            cover = poster.ifBlank { articleCover },
            source = source,
            totalEps = 1,
            episodes = listOf(episode),
            lines = listOf(line),
            episodeLabel = "长视频",
        )
        DirectPlaybackStore.put(detail, stream)
        go(Routes.player(directSid, 1))
    }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
                .border(0.6.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)),
        ) {
            if (poster.isNotEmpty()) {
                SubcomposeAsyncImage(
                    model = poster,
                    contentDescription = caption.ifEmpty { "视频封面" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {},
                    error = {},
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.38f)))))
            Box(
                Modifier
                    .fillMaxSize()
                    .pressClick(label = "播放视频") { openPlayer() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(58.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.48f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.PlayArrow, contentDescription = "播放视频", tint = Color.White, modifier = Modifier.size(30.dp)) }
            }
        }
        if (caption.isNotBlank()) {
            Text(
                caption,
                color = c.tertiary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}
