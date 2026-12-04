package app.iduanju.ui.tv.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.iduanju.ui.theme.IdjThemeColors
import app.iduanju.ui.tv.TvKey
import app.iduanju.ui.tv.TvKeys
import app.iduanju.ui.tv.focus.LocalTvHooks
import app.iduanju.ui.tv.focus.LocalTvRegistry
import app.iduanju.ui.tv.focus.tvFocus
import app.iduanju.ui.tv.theme.TvDimens

private const val FIELD_KEY = "text:field"
private const val DONE_KEY = "text:done"
private const val SECRET_DOT = "•"
private const val HINT = "OK 调起系统输入法；输入法完成键保存，返回键取消"
private val FieldShape = RoundedCornerShape(TvDimens.cellRadius)

/** 系统输入法文字输入弹层的参数。 */
data class TvTextEntrySpec(
    val title: String,
    val value: String = "",
    val placeholder: String = "",
    val isSecret: Boolean = false,
    val snippets: List<String> = emptyList(),
    val onSubmit: (String) -> Unit,
)

/** 一次输入会话：保留光标、输入法组合文本与编辑状态。 */
class TvTextEntrySession(val spec: TvTextEntrySpec, initial: String) {
    var value by mutableStateOf(TextFieldValue(initial, selection = TextRange(initial.length)))
    var isEditing by mutableStateOf(true)
}

/** 打开系统输入法弹层；完成时先关闭弹层再回调，返回键取消时不回调。 */
fun openTextEntry(host: TvOverlayHost, spec: TvTextEntrySpec) {
    val session = TvTextEntrySession(spec, spec.value)
    host.open(TvOverlaySpec(spec.title, HINT, TvOverlayVariant.Center, managesOwnFocus = true) {
        TvTextEntryBody(session, host)
    })
}

@Composable
private fun TvTextEntryBody(session: TvTextEntrySession, host: TvOverlayHost) {
    TextEntryKeys(session, host)
    Column(verticalArrangement = Arrangement.spacedBy(TvDimens.spaceMd)) {
        EntryField(session, host)
        SnippetRow(session)
        TvButton(DONE_KEY, "完成", { submit(session, host) }, zone = "text:actions")
    }
}

@Composable
private fun EntryField(session: TvTextEntrySession, host: TvOverlayHost) {
    if (session.isEditing) {
        SystemTextField(session, host)
    } else {
        EntryFieldButton(session)
    }
}

@Composable
private fun EntryFieldButton(session: TvTextEntrySession) {
    val focus = tvFocus(FIELD_KEY, { session.isEditing = true }, shape = FieldShape, zone = "text:field")
    val text = session.value.text
    val shown = if (session.spec.isSecret) SECRET_DOT.repeat(text.length) else text
    Box(
        focus.modifier.fillMaxWidth().height(36.dp).background(Color.White.copy(alpha = 0.07f), FieldShape)
            .border(1.dp, IdjThemeColors.glassBorder, FieldShape).padding(horizontal = TvDimens.spaceMd),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(shown.ifEmpty { session.spec.placeholder }, color = if (shown.isEmpty()) IdjThemeColors.secondary else IdjThemeColors.text, fontSize = TvDimens.textBody, maxLines = 1)
    }
}

@Composable
private fun SystemTextField(session: TvTextEntrySession, host: TvOverlayHost) {
    val keyboard = LocalSoftwareKeyboardController.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { requester.requestFocus() }
    BasicTextField(
        value = session.value,
        onValueChange = { session.value = it },
        modifier = Modifier.fillMaxWidth().height(36.dp).background(IdjThemeColors.text, FieldShape)
            .border(1.dp, IdjThemeColors.glassBorder, FieldShape).padding(horizontal = TvDimens.spaceMd)
            .focusRequester(requester).onFocusChanged { if (it.hasFocus) keyboard?.show() }.testTag(FIELD_KEY),
        textStyle = TextStyle(color = IdjThemeColors.bg, fontSize = TvDimens.textBody),
        cursorBrush = SolidColor(IdjThemeColors.bg),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (session.spec.isSecret) KeyboardType.Password else KeyboardType.Text, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); submit(session, host) }),
        visualTransformation = if (session.spec.isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { inner -> EntryDecoration(session.spec.placeholder, session.value.text.isEmpty(), inner) },
    )
}

@Composable
private fun EntryDecoration(placeholder: String, isEmpty: Boolean, inner: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.CenterStart) {
        if (isEmpty) Text(placeholder, color = IdjThemeColors.bg.copy(alpha = 0.6f), fontSize = TvDimens.textBody, maxLines = 1)
        inner()
    }
}

/** 快捷片段一次追加一整段，输入本身仍由系统输入法完成。 */
@Composable
private fun SnippetRow(session: TvTextEntrySession) {
    if (session.spec.snippets.isEmpty()) return
    TvChipRow(Modifier.fillMaxWidth()) {
        session.spec.snippets.forEachIndexed { index, snippet ->
            TvChip("text:snippet:$index", snippet, { append(session, snippet) }, zone = "text:snippets")
        }
    }
}

private fun append(session: TvTextEntrySession, text: String) {
    val updated = session.value.text + text
    session.value = TextFieldValue(updated, selection = TextRange(updated.length))
}

private fun submit(session: TvTextEntrySession, host: TvOverlayHost) {
    host.closeTop()
    session.spec.onSubmit(session.value.text)
}

@Composable
private fun TextEntryKeys(session: TvTextEntrySession, host: TvOverlayHost) {
    val hooks = LocalTvHooks.current
    val registry = LocalTvRegistry.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    hooks.isTextInputActive = session.isEditing
    DisposableEffect(host) {
        val layer = host.top
        layer?.onKey = { event -> handleEntryBack(session, event) }
        onDispose { layer?.onKey = null; hooks.isTextInputActive = false; keyboard?.hide() }
    }
    LaunchedEffect(session.isEditing) {
        if (session.isEditing) return@LaunchedEffect
        keyboard?.hide()
        focusManager.clearFocus()
        registry.requestFocus(FIELD_KEY)
    }
}

private fun handleEntryBack(session: TvTextEntrySession, event: androidx.compose.ui.input.key.KeyEvent): Boolean {
    if (!session.isEditing || TvKeys.from(event) != TvKey.Back) return false
    session.isEditing = false
    return true
}
