package gal.auriabus.app.ui.notices

import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import gal.auriabus.app.AppContainer
import gal.auriabus.app.R
import gal.auriabus.app.data.NoticesState
import gal.auriabus.app.data.db.NoticeRowDb
import gal.auriabus.app.ui.components.appViewModel
import gal.auriabus.app.ui.components.brandTopBarColors
import gal.auriabus.app.ui.theme.AuriaBusTheme
import gal.auriabus.core.avanza.AvanzaAvisos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class NoticesViewModel(private val c: AppContainer) : ViewModel() {
    val state = c.notices.state
    val notices = c.notices.notices.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val lastCheck = c.notices.lastCheck.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() = c.refreshNoticesNow()
    fun refreshIfStale() = c.refreshNoticesIfStale()
    fun markRead(id: String) = viewModelScope.launch { c.notices.markRead(id) }
    fun markAllRead() = viewModelScope.launch { c.notices.markAllRead() }
    suspend fun images(id: String) = c.notices.images(id)
}

private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d/M/yyyy HH:mm")

/** Avisos publicados por Avanza. Al actualizar se comparan con los guardados y se marcan los nuevos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoticesScreen() {
    val vm = appViewModel { NoticesViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val notices by vm.notices.collectAsStateWithLifecycle()
    val lastCheck by vm.lastCheck.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val loading = state is NoticesState.Loading

    // Al abrir la pestaña, buscar avisos nuevos si hace rato de la última vez.
    LaunchedEffect(Unit) { vm.refreshIfStale() }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.notices_title)) },
            actions = {
                if (notices.any { !it.read }) {
                    TextButton(onClick = { vm.markAllRead() }) {
                        Text(stringResource(R.string.notices_mark_all_read), color = Color.White)
                    }
                }
                IconButton(onClick = vm::refresh, enabled = !loading) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.notices_refresh))
                }
            },
            colors = brandTopBarColors(),
        )
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { StatusLine(state, lastCheck, notices.isEmpty(), loading) }
            items(notices, key = { it.id }) { notice ->
                NoticeCard(
                    notice = notice,
                    onOpen = { if (!notice.read) vm.markRead(notice.id) },
                    loadImages = { vm.images(notice.id) },
                )
            }
            item {
                TextButton(
                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, AvanzaAvisos.URL.toUri())) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.notices_open_web))
                }
            }
        }
    }
}

@Composable
private fun StatusLine(state: NoticesState, lastCheck: Long?, empty: Boolean, loading: Boolean) {
    val color = when (state) {
        is NoticesState.Failed -> MaterialTheme.colorScheme.error
        is NoticesState.Done -> if (state.fresh > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val text: String? = when {
        state is NoticesState.Failed && state.network -> stringResource(R.string.notices_failed_network)
        state is NoticesState.Failed -> stringResource(R.string.notices_failed_format)
        state is NoticesState.Done && state.fresh > 0 -> pluralStringResource(R.plurals.notices_new, state.fresh, state.fresh)
        loading -> stringResource(R.string.notices_checking)
        empty -> stringResource(R.string.notices_empty)
        lastCheck != null -> stringResource(
            R.string.notices_checked,
            Instant.ofEpochMilli(lastCheck).atZone(ZoneId.systemDefault()).format(DATE_TIME),
        )
        else -> null
    }
    if (text != null) Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun NoticeCard(notice: NoticeRowDb, onOpen: () -> Unit, loadImages: suspend () -> List<String>) {
    var expanded by rememberSaveable(notice.id) { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(
            Modifier
                .clickable {
                    expanded = !expanded
                    if (expanded) onOpen()
                }
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (!notice.read) {
                        Text(
                            stringResource(R.string.notices_badge_new),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(notice.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (notice.body.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    notice.body,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (!expanded) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.notices_only_image),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (expanded && notice.hasImages) {
                Spacer(Modifier.height(12.dp))
                NoticeImages(loadImages)
            }
        }
    }
}

@Composable
private fun NoticeImages(load: suspend () -> List<String>) {
    val images by produceState<List<ImageBitmap>?>(initialValue = null) {
        val data = load()
        value = withContext(Dispatchers.Default) { data.mapNotNull(::decodeDataUri) }
    }
    when (val list = images) {
        null -> CircularProgressIndicator(Modifier.size(24.dp))
        else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            list.forEach { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                )
            }
        }
    }
}

/** Decodifica un «data:image/…;base64,…», reduciéndolo si viene enorme. */
private fun decodeDataUri(uri: String): ImageBitmap? {
    val comma = uri.indexOf(',')
    if (comma < 0) return null
    val bytes = runCatching { Base64.decode(uri.substring(comma + 1), Base64.DEFAULT) }.getOrNull() ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 1440) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap() }.getOrNull()
}

@Preview(name = "Avisos", showBackground = true, widthDp = 420)
@Composable
private fun NoticeCardsPreview() {
    AuriaBusTheme {
        Column(
            Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(pluralStringResource(R.plurals.notices_new, 2, 2), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
            NoticeCard(
                NoticeRowDb(
                    id = "obras-na-rua-vasco-diaz-tanco",
                    title = "OBRAS NA RUA VASCO DIAZ TANCO",
                    body = "Comunícase ás persoas usuarias do transporte urbano de Ourense que, con motivo das obras " +
                        "na rúa Vasco Díaz Tanco, a partir do luns día 21 de decembro e ata a finalización dos traballos, " +
                        "producirase un corte de tráfico en dita rúa.",
                    hasImages = false,
                    read = false,
                    firstSeen = 0,
                ),
                onOpen = {},
                loadImages = { emptyList() },
            )
            NoticeCard(
                NoticeRowDb("tren-turistico-de-nadal", "TREN TURISTICO DE NADAL", "", hasImages = true, read = true, firstSeen = 0),
                onOpen = {},
                loadImages = { emptyList() },
            )
        }
    }
}


