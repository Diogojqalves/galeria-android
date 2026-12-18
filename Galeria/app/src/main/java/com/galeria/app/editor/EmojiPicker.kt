package com.galeria.app.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Curated emoji set (system emoji font, no library). */
val EMOJI_CATEGORIES: List<Pair<String, List<String>>> = listOf(
    "Caras" to listOf(
        "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊", "😇", "🙂", "😉", "😍", "🥰", "😘", "😋",
        "😜", "🤪", "😎", "🤩", "🥳", "😏", "😢", "😭", "😤", "😡", "🤯", "😱", "🥶", "😴", "🤔", "🤗",
    ),
    "Gestos" to listOf(
        "👍", "👎", "👏", "🙌", "🙏", "👌", "✌️", "🤞", "🤟", "🤙", "👋", "💪", "👀", "🫶", "👉", "☝️",
    ),
    "Corações" to listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "💕", "💖", "💔", "💯"),
    "Animais e natureza" to listOf(
        "🐶", "🐱", "🐭", "🐰", "🦊", "🐻", "🐼", "🐨", "🦁", "🐮", "🐷", "🐸", "🐵", "🐔", "🐧", "🦋",
        "🌸", "🌻", "🌹", "🌳", "🌈", "☀️", "🌙", "⭐", "⚡", "🔥", "❄️", "🌊",
    ),
    "Comida" to listOf("🍎", "🍓", "🍉", "🍕", "🍔", "🍟", "🌭", "🍰", "🎂", "🍦", "🍩", "☕", "🍺", "🍷", "🥂", "🍿"),
    "Atividades e objetos" to listOf(
        "⚽", "🏀", "🎾", "🏆", "🎉", "🎈", "🎁", "🎵", "🎸", "📷", "💡", "📌", "✈️", "🚗", "🏠", "⏰",
    ),
    "Símbolos" to listOf("✅", "❌", "❗", "❓", "⚠️", "💥", "💤", "💬", "➡️", "⬅️", "⬆️", "⬇️", "🔴", "🟢", "🔵", "✨"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmojiPickerSheet(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(52.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).padding(horizontal = 8.dp),
        ) {
            EMOJI_CATEGORIES.forEach { (name, list) ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
                    )
                }
                items(list) { e ->
                    Box(
                        Modifier
                            .size(52.dp)
                            .clickable { onPick(e) }
                            .semantics { contentDescription = "Emoji $e" },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 30.sp) }
                }
            }
        }
    }
}
