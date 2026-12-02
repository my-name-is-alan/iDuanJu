package app.iduanju.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import app.iduanju.ui.tv.components.TvButton
import app.iduanju.ui.tv.focus.LocalTvToast
import app.iduanju.ui.tv.focus.TvPage
import app.iduanju.ui.tv.theme.TvDimens
import app.iduanju.ui.theme.IdjThemeColors

private const val PLACEHOLDER_KEY = "placeholder:action"

/** 尚未实现的页面占位：保证侧栏切换与返回层级可验证，后续里程碑逐个替换。 */
@Composable
fun TvPlaceholder(title: String, routeKey: String) {
    val toast = LocalTvToast.current
    TvPage(routeKey = routeKey, modifier = Modifier.fillMaxSize(), initialFocus = { PLACEHOLDER_KEY }) {
        Column(Modifier.fillMaxSize().padding(TvDimens.contentLeft), verticalArrangement = Arrangement.spacedBy(TvDimens.spaceLg, androidx.compose.ui.Alignment.CenterVertically)) {
            Text(title, color = IdjThemeColors.text, fontSize = TvDimens.textDisplay, fontWeight = FontWeight.ExtraBold)
            TvButton(key = PLACEHOLDER_KEY, text = "占位", onClick = { toast.show("「$title」尚未实现") })
        }
    }
}
