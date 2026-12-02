package app.iduanju.ui.tv.player

import androidx.compose.runtime.Composable
import app.iduanju.ui.tv.TvPlaceholder
import app.iduanju.ui.tv.TvRoutes

@Composable
fun TvPlayerScreen(seriesId: String, startEp: Int) = TvPlaceholder("播放 $seriesId · $startEp", "${TvRoutes.PLAYER}/$seriesId/$startEp")
