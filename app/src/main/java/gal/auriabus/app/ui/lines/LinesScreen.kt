package gal.auriabus.app.ui.lines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import gal.auriabus.app.AppContainer
import gal.auriabus.app.R
import gal.auriabus.app.ui.components.LineBadge
import gal.auriabus.app.ui.components.appViewModel
import gal.auriabus.app.ui.components.brandTopBarColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class LinesViewModel(c: AppContainer) : ViewModel() {
    val lines = c.lines.lines.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinesScreen(onOpenLine: (String) -> Unit, onOpenData: () -> Unit) {
    val vm = appViewModel { LinesViewModel(it) }
    val lines by vm.lines.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.lines_title)) },
            actions = {
                IconButton(onClick = onOpenData) { Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.data_settings)) }
            },
            colors = brandTopBarColors(),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(lines, key = { it.name }) { line ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenLine(line.name) }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LineBadge(line.name, line.color, Modifier.width(56.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = line.longName.ifBlank { stringResource(R.string.line_n, line.name) },
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
