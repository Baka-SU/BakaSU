package org.bakasu.bakasu.ui.wear.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

@Composable
fun InfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    largeIcon: Boolean = false,
    labelStyle: TextStyle = MaterialTheme.typography.labelMedium,
) {
    InfoRow(label, value, labelStyle) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(if (largeIcon) ButtonDefaults.LargeIconSize else ButtonDefaults.IconSize),
        )
    }
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    labelStyle: TextStyle = MaterialTheme.typography.labelMedium,
    icon: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        icon()
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Column(Modifier.weight(1f)) {
            Text(label, style = labelStyle)
            Text(
                value,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
