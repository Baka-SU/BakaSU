package org.bakasu.bakasu.data.settings

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import java.util.Locale
import org.bakasu.bakasu.data.AppSettingsRepository

fun launchSystemLanguageSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        try {
            val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }
}

class LocaleHelper(
    private val settings: AppSettingsRepository,
) {
    fun applyLanguage(context: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return context
        }

        val localeTag = settings.platform.value.locale

        if (localeTag == "system") return context
        val configuration = Configuration()
        ConfigurationCompat.setLocales(configuration, LocaleListCompat.create(parseLocaleTag(localeTag)))
        return context.createConfigurationContext(configuration)
    }

    private fun parseLocaleTag(tag: String): Locale = try {
        if (tag.contains("_")) {
            val parts = tag.split("_")
            Locale.Builder()
                .setLanguage(parts[0])
                .setRegion(parts.getOrNull(1) ?: "")
                .build()
        } else {
            Locale.Builder()
                .setLanguage(tag)
                .build()
        }
    } catch (_: Exception) {
        Locale.getDefault()
    }

    fun getCurrentAppLocale(context: Context): Locale? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        try {
            val localeManager =
                context.getSystemService(Context.LOCALE_SERVICE) as? android.app.LocaleManager
            val locales = localeManager?.applicationLocales
            if (locales != null && !locales.isEmpty) {
                locales.get(0)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    } else {
        val localeTag = settings.platform.value.locale
        if (localeTag == "system") {
            null
        } else {
            parseLocaleTag(localeTag)
        }
    }
}
