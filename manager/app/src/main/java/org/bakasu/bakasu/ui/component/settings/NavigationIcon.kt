package org.bakasu.bakasu.ui.component.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.twotone.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bakasu.bakasu.R
import org.bakasu.bakasu.ui.component.TopBarIconPill
import org.bakasu.bakasu.ui.component.isGlassTopAppBarActive

/**
 * A standardized back button for the application.
 *
 * This composable encapsulates the specific styling for the navigation icon,
 * making it reusable across different screens.
 *
 * @param modifier The Modifier to be applied to this button.
 * @param onClick The lambda to be executed when the button is clicked.
 * @param icon The vector asset to be displayed inside the button. Defaults to a back arrow.
 * @param contentDescription The content description for accessibility.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppBackButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    icon: ImageVector = Icons.AutoMirrored.TwoTone.ArrowBack, // Default icon is ArrowBack
    contentDescription: String = stringResource(id = R.string.back),
) {
    Row {
        if (isGlassTopAppBarActive) {
            TopBarIconPill(onClick = onClick, modifier = modifier) {
                Icon(imageVector = icon, contentDescription = contentDescription)
            }
        } else {
            IconButton(
                onClick = onClick,
                modifier = modifier.size(36.dp),
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    containerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f),
                ),
            ) {
                Icon(imageVector = icon, contentDescription = contentDescription)
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}
