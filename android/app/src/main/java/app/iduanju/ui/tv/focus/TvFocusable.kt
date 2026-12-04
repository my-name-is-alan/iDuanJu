package app.iduanju.ui.tv.focus

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import app.iduanju.ui.tv.TvKey
import app.iduanju.ui.tv.theme.TvDimens

/** tvFocus 的结果：要挂到节点上的 Modifier 与焦点状态（组件据此切换配色）。 */
@Stable
class TvFocusState internal constructor(
    val modifier: Modifier,
    val isFocused: State<Boolean>,
    internal val requester: FocusRequester,
) {
    val focused: Boolean get() = isFocused.value
}

/**
 * 可聚焦元素的统一入口：testTag 即焦点 key（与原型 data-focus 一致），
 * 聚焦时放大 1.08 倍并加 accent 焦点环；OK 键由根节点分派到 [onClick]。
 * @param nav 显式方向目标（原型 data-nav-*），值为目标 key 或 [TvFocusEngine.NONE]
 */
@Composable
fun tvFocus(
    key: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    zone: String? = null,
    nav: Map<TvKey.Direction, String> = emptyMap(),
    enabled: Boolean = true,
    onFocused: (() -> Unit)? = null,
    retainFocusWhenDisabled: Boolean = false,
    showFocusRing: Boolean = true,
    scaleOnFocus: Boolean = true,
): TvFocusState {
    val registry = LocalTvRegistry.current
    val scope = LocalTvFocusScope.current
    val catchAll = LocalTvCatchAll.current
    val clipId = LocalTvClipId.current
    val requester = remember(key) { FocusRequester() }
    val node = remember(key) { TvFocusNode(key, zone, nav, requester, scope, catchAll) }
    val latestOnClick by rememberUpdatedState(onClick)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnFocused by rememberUpdatedState(onFocused)
    val focusState = remember(key) { mutableStateOf(false) }
    val focusObserver = remember(registry, node) {
        Modifier.onFocusChanged { state ->
            val focused = state.isFocused
            if (focusState.value != focused) {
                focusState.value = focused
                if (focused) {
                    registry.noteFocused(key)
                    latestOnFocused?.invoke()
                } else {
                    registry.noteFocusLost(key, node)
                }
            }
        }
    }
    DisposableEffect(key, scope, catchAll, nav) {
        node.scope = scope
        node.catchAll = catchAll
        node.nav = nav
        node.onClick = { if (latestEnabled) latestOnClick() }
        registry.register(node)
        onDispose { registry.unregister(key, node) }
    }
    val isFocused by focusState
    val legacy = android.os.Build.VERSION.SDK_INT <= android.os.Build.VERSION_CODES.M
    val scale = if (legacy || !scaleOnFocus) 1f else animateFloatAsState(if (isFocused) TvDimens.FOCUS_SCALE else 1f, tween(105), label = "tvFocusScale").value
    val ringAlpha = if (!showFocusRing) 0f else if (legacy) {
        if (isFocused) 1f else 0f
    } else animateFloatAsState(if (isFocused) 1f else 0f, tween(105), label = "tvFocusRing").value
    val accent = app.iduanju.ui.theme.IdjThemeColors.accent
    val ring = if (showFocusRing && ringAlpha > 0f) Modifier.border(TvDimens.focusRing, accent.copy(alpha = ringAlpha), shape) else Modifier
    val focusModifier = modifier
        .testTag(key)
        .onGloballyPositioned { coords ->
            node.bounds = coords.boundsInRoot()
            node.clipId = clipId
        }
        .focusRequester(requester)
        .then(focusObserver)
        .focusable(enabled = enabled || retainFocusWhenDisabled)
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .then(ring)
        .semantics(mergeDescendants = true) {
            if (!enabled) disabled()
            onClick { if (latestEnabled) { latestOnClick(); true } else false }
        }
    return TvFocusState(focusModifier, focusState, requester)
}
