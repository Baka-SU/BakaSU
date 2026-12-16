package org.bakasu.bakasu.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.materialkolor.dynamiccolor.ColorSpec
import java.util.Locale
import org.bakasu.bakasu.R
import org.bakasu.bakasu.domain.model.PaletteStyle

fun Locale.settingTag(): String = when {
    this == Locale.ROOT -> "system"
    country.isEmpty() -> language
    else -> "${language}_$country"
}

@Composable
fun paletteLabel(style: PaletteStyle) = stringResource(style.label)

@Composable
fun colorSpecLabel(spec: ColorSpec.SpecVersion) = stringResource(R.string.color_spec, spec.name.removePrefix("SPEC_"))
