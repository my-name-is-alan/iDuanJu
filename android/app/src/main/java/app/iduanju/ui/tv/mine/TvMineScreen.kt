package app.iduanju.ui.tv.mine

import androidx.compose.runtime.Composable
import app.iduanju.ui.tv.TvPlaceholder
import app.iduanju.ui.tv.TvRoutes

@Composable
fun TvMineScreen() = TvPlaceholder("我的", TvRoutes.MINE)

@Composable
fun TvHistoryScreen() = TvPlaceholder("观看历史", TvRoutes.HISTORY)

@Composable
fun TvFavoritesScreen() = TvPlaceholder("我的收藏", TvRoutes.FAVORITES)

@Composable
fun TvCollectionScreen(title: String, ids: List<String>) = TvPlaceholder(title, "collection/$title")
