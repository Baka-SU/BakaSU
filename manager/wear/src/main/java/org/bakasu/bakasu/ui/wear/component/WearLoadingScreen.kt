package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ArcProgressIndicator
import androidx.wear.compose.material3.ArcProgressIndicatorDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.viewmodel.SettingsViewModel
import org.bakasu.bakasu.wear.R as WearR
import org.koin.compose.viewmodel.koinViewModel

/** Startup content for [androidx.wear.compose.material3.AppScaffold], which owns the time display. */
@Composable
fun WearLoadingScreen() {
    val context = LocalContext.current
    val settings by koinViewModel<SettingsViewModel>().uiState.collectAsStateWithLifecycle()
    val icon = remember(context, settings.useAltIcon) {
        ContextCompat.getDrawable(context, if (settings.useAltIcon) R.mipmap.ic_launcher_alt else R.mipmap.ic_launcher)
    }
    val loading = stringResource(WearR.string.wear_loading)
    val round = LocalConfiguration.current.isScreenRound
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val iconSize = (minOf(maxWidth, maxHeight) * 0.27f).coerceIn(48.dp, 72.dp)
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        ) {
            Image(rememberDrawablePainter(icon), null, Modifier.size(iconSize))
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            // The arc is a slice of the round bezel, so a square screen gets its own ring below the
            // title instead of a circle laid over the centred icon and name.
            if (!round) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = loading })
            }
        }
        if (round) {
            ArcProgressIndicator(
                Modifier.align(Alignment.Center).size(ArcProgressIndicatorDefaults.recommendedIndeterminateDiameter)
                    .semantics { contentDescription = loading },
            )
        }
    }
}
