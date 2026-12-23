package com.example.apiarymanager.ui

import com.example.apiarymanager.R
import androidx.compose.ui.res.stringResource
import android.view.ViewGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

@Composable
internal fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
internal fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/** Заголовок прокручивается вместе со списком. RecyclerView переиспользует карточки Compose. */
@Composable
internal fun <T> RecordList(
    items: List<T>,
    empty: String,
    header: @Composable () -> Unit,
    row: @Composable (T) -> Unit,
) {
    val latestHeader by rememberUpdatedState(header)
    val latestRow by rememberUpdatedState(row)
    val latestEmpty by rememberUpdatedState(empty)
    val adapter = remember {
        RecordAdapter<T>(
            header = { latestHeader() },
            row = { if (it == null) Text(latestEmpty) else latestRow(it) },
        )
    }
    var position by rememberSaveable { mutableIntStateOf(0) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            RecyclerView(context).apply {
                val manager = LinearLayoutManager(context)
                layoutManager = manager
                this.adapter = adapter
                manager.scrollToPositionWithOffset(position, offset)
                addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(view: RecyclerView, dx: Int, dy: Int) {
                        val first = manager.findFirstVisibleItemPosition()
                        if (first >= 0) {
                            position = first
                            offset = manager.findViewByPosition(first)?.top ?: 0
                        }
                    }
                })
            }
        },
        update = { adapter.submit(items) },
    )
}

private class RecordHolder(val view: ComposeView) : RecyclerView.ViewHolder(view)

private class RecordAdapter<T>(
    val header: @Composable () -> Unit,
    val row: @Composable (T?) -> Unit,
) : RecyclerView.Adapter<RecordHolder>() {
    private var items = emptyList<T>()

    @Suppress("NotifyDataSetChanged")
    fun submit(values: List<T>) {
        if (items == values) return
        items = values
        notifyDataSetChanged()
    }

    override fun getItemCount() = 1 + items.size.coerceAtLeast(1)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecordHolder {
        val view = ComposeView(parent.context)
        view.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return RecordHolder(view)
    }

    override fun onBindViewHolder(holder: RecordHolder, position: Int) {
        val item = items.getOrNull(position - 1)
        holder.view.setContent {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (position == 0) header() else row(item)
            }
        }
    }
}

@Composable
internal fun Actions(onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onEdit) { Text(stringResource(R.string.edit)) }
        TextButton(onClick = onDelete) { Text(stringResource(R.string.delete_record), color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun <T> Choice(label: String, items: List<T>, display: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(label) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            items.forEach { value ->
                DropdownMenuItem(text = { Text(display(value)) }, onClick = {
                    expanded = false
                    onSelect(value)
                })
            }
        }
    }
}
