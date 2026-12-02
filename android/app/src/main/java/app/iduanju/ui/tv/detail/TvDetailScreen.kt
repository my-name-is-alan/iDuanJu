package app.iduanju.ui.tv.detail

import androidx.compose.runtime.Composable
import app.iduanju.ui.tv.TvPlaceholder
import app.iduanju.ui.tv.TvRoutes

@Composable
fun TvDetailScreen(seriesId: String) = TvPlaceholder("详情 $seriesId", "${TvRoutes.DETAIL}/$seriesId")
