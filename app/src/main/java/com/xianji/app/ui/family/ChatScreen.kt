package com.xianji.app.ui.family

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.AppContainer
import com.xianji.app.R
import com.xianji.app.data.ChatMessage
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.Member
import com.xianji.app.domain.Fmt
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.CircleIconButton
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.inAllLanguages
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatUi(
    val loaded: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
    val members: List<Member> = emptyList(),
    val prefs: FamilyPrefs = FamilyPrefs(),
)

class ChatViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<ChatUi> = combine(c.chat.observeRecent(), c.members.observeAll(), c.family.prefs) { m, members, p ->
        ChatUi(true, m, members, p)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUi())

    fun send(text: String, mentions: Set<String>) = viewModelScope.launch { c.chat.send(text, mentions) }
    fun markRead() = viewModelScope.launch { c.chat.markRead() }
}

/** 一行要显示的内容：时间分隔，或一条消息（同一个人连续发的只在第一条显示名字）。 */
private sealed interface ChatRow {
    data class Time(val at: Long) : ChatRow
    data class Bubble(val message: ChatMessage, val mine: Boolean, val showAuthor: Boolean) : ChatRow
}

@Composable
fun ChatScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> ChatViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = Xj.colors
    val me = state.prefs.myId
    val everyone = stringResource(R.string.chat_everyone)
    val names = remember(state.members, everyone) { state.members.associate { it.id to it.name } + (ChatMessage.ALL to everyone) }
    val avatars = remember(state.members) { state.members.associate { it.id to it.avatar } }
    val context = LocalContext.current
    val everyoneTags = remember(context) { context.inAllLanguages(R.string.chat_everyone) }

    LaunchedEffect(state.messages.size) { vm.markRead() }

    var input by remember { mutableStateOf(TextFieldValue("")) }
    var mentions by remember { mutableStateOf(setOf<String>()) }
    var picking by remember { mutableStateOf(false) }
    var pickReplacesAt by remember { mutableStateOf(false) }

    fun pick(id: String) {
        val name = names[id] ?: return
        val base = if (pickReplacesAt) input.text.dropLast(1) else input.text
        val text = "$base@$name "
        input = TextFieldValue(text, TextRange(text.length))
        mentions = mentions + id
        picking = false
    }

    val rows = remember(state.messages, me) { buildRows(state.messages, me) }

    Column(Modifier.fillMaxSize().background(c.surface).imePadding()) {
        val people = pluralStringResource(R.plurals.chat_people, state.members.size, state.members.size)
        BackHeader(state.prefs.family?.name?.let { "$it · $people" } ?: stringResource(R.string.family_chat), onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (state.loaded && rows.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    MemberAvatar(state.prefs.family?.name ?: stringResource(R.string.family_chat), "family", isMe = true, size = 64.dp)
                    Text(stringResource(R.string.chat_empty_title), Modifier.padding(top = 12.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Text(stringResource(R.string.chat_empty_text), fontSize = 14.sp, color = c.textMuted, textAlign = TextAlign.Center)
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(rows.asReversed()) { row ->
                    when (row) {
                        is ChatRow.Time -> Text(
                            Fmt.stamp(res(), row.at, LocalDate.now()),
                            Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            fontSize = 12.sp,
                            color = c.textMuted,
                            textAlign = TextAlign.Center,
                        )
                        is ChatRow.Bubble -> if (row.message.content != null) ReportMessage(row.message) else Bubble(row, names, avatars, everyoneTags, me)
                    }
                }
            }
        }

        if (picking) {
            MentionPicker(state.members.filter { it.id != me }, onPick = ::pick, onClose = { picking = false })
        }

        XDivider()
        Row(
            Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CircleIconButton(XjIcons.At, stringResource(R.string.chat_mention), { pickReplacesAt = false; picking = !picking }, background = Color.Transparent, tint = c.accent)
            val messageLabel = stringResource(R.string.chat_message)
            BasicTextField(
                value = input,
                onValueChange = { next ->
                    // 刚打了一个 @，弹出成员列表
                    if (next.text.length == input.text.length + 1 && next.text.endsWith("@")) {
                        pickReplacesAt = true
                        picking = true
                    }
                    input = next
                },
                textStyle = TextStyle(fontSize = 16.sp, color = c.text),
                cursorBrush = SolidColor(c.primary),
                maxLines = 4,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(c.field)
                    .semantics { contentDescription = messageLabel },
                decorationBox = { inner ->
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
                        if (input.text.isEmpty()) Text(stringResource(R.string.chat_input_hint), color = c.textMuted, fontSize = 16.sp)
                        inner()
                    }
                },
            )
            val canSend = input.text.isNotBlank()
            CircleIconButton(
                XjIcons.Send,
                stringResource(R.string.chat_send),
                {
                    val text = input.text.trim()
                    val used = mentions.filter { id -> names[id]?.let { text.contains("@$it") } == true }.toSet()
                    vm.send(text, used)
                    input = TextFieldValue("")
                    mentions = emptySet()
                    picking = false
                },
                background = if (canSend) c.primary else c.control,
                tint = if (canSend) c.onPrimary else c.textMuted,
                enabled = canSend,
            )
        }
    }
}

private fun buildRows(messages: List<ChatMessage>, me: String): List<ChatRow> {
    val rows = mutableListOf<ChatRow>()
    var previous: ChatMessage? = null
    for (m in messages) {
        val newTime = previous == null || m.createdAt - previous.createdAt > 10 * 60_000
        if (newTime) rows += ChatRow.Time(m.createdAt)
        rows += ChatRow.Bubble(m, m.authorId == me, showAuthor = newTime || previous?.authorId != m.authorId)
        previous = m
    }
    return rows
}

@Composable
private fun Bubble(row: ChatRow.Bubble, names: Map<String, String>, avatars: Map<String, String?>, everyoneTags: List<String>, me: String) {
    val c = Xj.colors
    val m = row.message
    val text = highlightMentions(m, names, everyoneTags, if (row.mine) Color.White else c.link)
    // 改过称呼的家人，旧消息也显示新称呼
    val author = names[m.authorId] ?: m.authorName
    if (row.mine) {
        Row(Modifier.fillMaxWidth().padding(top = if (row.showAuthor) 6.dp else 0.dp), horizontalArrangement = Arrangement.End) {
            Text(
                text,
                Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(18.dp)).background(c.primary).padding(horizontal = 14.dp, vertical = 9.dp),
                color = c.onPrimary,
                fontSize = 16.sp,
            )
        }
    } else {
        val mentionsMe = m.mentionsMe(me)
        Row(Modifier.fillMaxWidth().padding(top = if (row.showAuthor) 6.dp else 0.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(32.dp)) {
                if (row.showAuthor) MemberAvatar(author, m.authorId, isMe = false, size = 32.dp, avatar = avatars[m.authorId])
            }
            Column {
                if (row.showAuthor) Text(author, Modifier.padding(start = 12.dp, bottom = 2.dp), fontSize = 12.sp, color = c.textMuted)
                Text(
                    text,
                    Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(18.dp)).background(if (mentionsMe) c.tint else c.field)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    color = c.text,
                    fontSize = 16.sp,
                )
            }
        }
    }
}

/** 把消息里「@名字」加粗显示。@所有人按每种语言的说法都找一遍。 */
private fun highlightMentions(m: ChatMessage, names: Map<String, String>, everyoneTags: List<String>, color: Color): AnnotatedString {
    val tags = m.mentionIds.flatMap { id -> if (id == ChatMessage.ALL) everyoneTags else listOfNotNull(names[id]) }.map { "@$it" }
    if (tags.isEmpty()) return AnnotatedString(m.text)
    return buildAnnotatedString {
        append(m.text)
        for (tag in tags) {
            var start = m.text.indexOf(tag)
            while (start >= 0) {
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color), start, start + tag.length)
                start = m.text.indexOf(tag, start + tag.length)
            }
        }
    }
}

@Composable
private fun MentionPicker(members: List<Member>, onPick: (String) -> Unit, onClose: () -> Unit) {
    val c = Xj.colors
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        XDivider()
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.chat_mention_who), Modifier.weight(1f), fontSize = 13.sp, color = c.textMuted)
            CircleIconButton(XjIcons.Close, stringResource(R.string.close), onClose, background = Color.Transparent, tint = c.textMuted, iconSize = 18.dp)
        }
        PickRow(stringResource(R.string.chat_everyone).replaceFirstChar { it.uppercase() }, ChatMessage.ALL, isAll = true, onPick)
        members.forEach { PickRow(it.name, it.id, isAll = false, onPick, it.avatar) }
        Spacer(Modifier.size(4.dp))
    }
}

@Composable
private fun PickRow(name: String, id: String, isAll: Boolean, onPick: (String) -> Unit, avatar: String? = null) {
    val c = Xj.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(id) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MemberAvatar(if (isAll) stringResource(R.string.chat_everyone_avatar) else name, id, isMe = isAll, size = 36.dp, avatar = avatar)
        Text(name, fontSize = 16.sp, color = c.text)
    }
}
