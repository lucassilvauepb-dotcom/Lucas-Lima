package com.cinelume.iptv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cinelume.iptv.domain.model.catalogKey
import com.cinelume.iptv.ui.theme.CinemaCardSurface
import com.cinelume.iptv.ui.theme.TextPrimary

/** A searchable index, not a replacement for the existing Home/category rails. */
@Composable
internal fun CatalogCategoryDialog(
    categories: List<String>,
    isTv: Boolean,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val closeFocus = remember { FocusRequester() }
    val filtered = remember(categories, query) {
        val key = catalogKey(query)
        categories.filter { catalogKey(it).contains(key) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(if (isTv) 0.78f else 0.94f).fillMaxHeight(0.82f)
                .background(CinemaCardSurface, RoundedCornerShape(18.dp)).imePadding().padding(16.dp)
                .testTag("catalog_category_dialog"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LaunchedEffect(isTv) {
                if (isTv) { withFrameNanos { }; runCatching { closeFocus.requestFocus() } }
            }
            CategoryDialogButton("Fechar", isTv, Modifier.focusRequester(closeFocus), onDismiss)
            Text("Todas as categorias", color = TextPrimary)
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Buscar categoria") }, modifier = Modifier.fillMaxWidth().testTag("catalog_category_search")
            )
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (query.isBlank()) item(key = "all") {
                    CategoryDialogButton("Todos os conteúdos", isTv, Modifier.fillMaxWidth()) { onSelect(null); onDismiss() }
                }
                items(filtered, key = { "category:$it" }) { category ->
                    CategoryDialogButton(category, isTv, Modifier.fillMaxWidth()) { onSelect(category); onDismiss() }
                }
                if (filtered.isEmpty()) item(key = "empty") { Text("Nenhuma categoria encontrada.", color = TextPrimary) }
            }
        }
    }
}

@Composable
private fun CategoryDialogButton(label: String, isTv: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (isTv) {
        androidx.tv.material3.OutlinedButton(onClick = onClick, modifier = modifier) {
            androidx.tv.material3.Text(label)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier) { Text(label) }
    }
}
