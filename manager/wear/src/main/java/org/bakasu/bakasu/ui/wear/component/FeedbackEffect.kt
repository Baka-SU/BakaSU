package org.bakasu.bakasu.ui.wear.component

import android.widget.Toast.LENGTH_SHORT
import android.widget.Toast.makeText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

@Composable
fun FeedbackEffect(message: String?, onShown: () -> Unit) {
    val context = LocalContext.current
    val consume = rememberUpdatedState(onShown)
    LaunchedEffect(message, context) {
        if (message != null) {
            makeText(context, message, LENGTH_SHORT).show()
            consume.value()
        }
    }
}
