package gal.auriabus.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import gal.auriabus.app.AppContainer
import gal.auriabus.app.AuriaBusApp
import gal.auriabus.app.R
import gal.auriabus.app.ui.theme.BrandAmber
import gal.auriabus.app.ui.theme.BrandTeal
import gal.auriabus.core.DataSource

/** Crea un ViewModel con acceso a las dependencias de la app. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val container = (LocalContext.current.applicationContext as AuriaBusApp).container
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}

/** "RRGGBB" → color; null si no es válido. */
fun parseHexColor(hex: String?): Color? {
    if (hex == null || hex.length != 6) return null
    return hex.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}

/** Color de fondo de una línea: el que publica Avanza o, si no trae, el verde azulado de marca. */
fun lineColor(hex: String?): Color = parseHexColor(hex) ?: BrandTeal

fun onLineColor(background: Color): Color = if (background.luminance() > 0.55f) Color(0xFF0F2227) else Color.White

/** Número de línea sobre su color. */
@Composable
fun LineBadge(name: String, colorHex: String?, modifier: Modifier = Modifier) {
    val bg = lineColor(colorHex)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 40.dp)
            .background(bg, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, color = onLineColor(bg), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** Etiqueta que dice de dónde sale el dato: "En vivo" (ámbar), "Horario" (oficial, verde) o "Estimado" (neutro). */
@Composable
fun SourceTag(source: DataSource, modifier: Modifier = Modifier) {
    val (label, bg, fg) = when (source) {
        DataSource.LIVE -> Triple(R.string.source_live, BrandAmber, Color(0xFF2B1B00))
        DataSource.SCHEDULE -> Triple(R.string.source_schedule, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        DataSource.ESTIMATED -> Triple(R.string.source_estimated, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(
        text = stringResource(label),
        color = fg,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Símbolo y nombre de la marca, para la barra superior de la pantalla principal. */
@Composable
fun BrandTitle() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.logo_symbol), contentDescription = null, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
    }
}

/** Barra superior con el color de marca. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun brandTopBarColors(): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
    containerColor = BrandTeal,
    titleContentColor = Color.White,
    navigationIconContentColor = Color.White,
    actionIconContentColor = Color.White,
)
