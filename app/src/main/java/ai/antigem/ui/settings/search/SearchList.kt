package ai.antigem.ui.settings.search

import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.components.SettingsList
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Record intervals, not composed rows. Conditional items and variable-size collections
 * advance the very same cursor that writes the lazy list. Only a dynamic language target
 * needs a lookup inside a collection. */
internal class SearchItems(private val wanted: String?) {
    private val intervals = mutableListOf<LazyListScope.() -> Unit>()
    private var cursor = 0
    var index = -1
        private set

    fun item(key: String? = null, contentType: Any? = null, body: @Composable LazyItemScope.() -> Unit) {
        if (key != null && key == wanted) index = cursor
        intervals.add { this.item(key, contentType, body) }
        cursor++
    }

    fun items(count: Int, key: (Int) -> Any, contentType: (Int) -> Any? = { null },
        body: @Composable LazyItemScope.(Int) -> Unit) {
        if (wanted?.startsWith("lang:") == true && index < 0) {
            val offset = (0 until count).firstOrNull { key(it) == wanted }
            if (offset != null) index = cursor + offset
        }
        intervals.add { this.items(count, key, contentType, body) }
        cursor += count
    }

    fun <T> items(values: List<T>, key: (T) -> Any, contentType: (T) -> Any? = { null },
        body: @Composable LazyItemScope.(T) -> Unit) {
        items(values.size, { key(values[it]) }, { contentType(values[it]) }) { body(values[it]) }
    }

    fun <T> itemsIndexed(values: List<T>, key: (Int, T) -> Any,
        body: @Composable LazyItemScope.(Int, T) -> Unit) {
        items(values.size, { key(it, values[it]) }) { body(it, values[it]) }
    }

    fun emit(scope: LazyListScope) = intervals.forEach { it(scope) }
}

@Composable
internal fun SearchList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues? = null,
    spacing: Dp = 0.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(spacing),
    complete: Boolean = true,
    keyFor: (SearchTarget) -> String,
    content: SearchItems.() -> Unit
) {
    val nav = LocalSettingsSearchNav.current
    val target = nav?.target
    val model = SearchItems(target?.let(keyFor)).apply(content)
    if (nav != null && target != null && LocalSettingsReady.current) {
        LaunchedEffect(target.token, model.index, complete) {
            if (model.index >= 0) state.scrollToItem(model.index)
            else if (complete) nav.missing(target)
        }
    }
    if (contentPadding == null) SettingsList(modifier, state, spacing) { model.emit(this) }
    else LazyColumn(modifier, state, contentPadding, verticalArrangement = verticalArrangement) { model.emit(this) }
}
