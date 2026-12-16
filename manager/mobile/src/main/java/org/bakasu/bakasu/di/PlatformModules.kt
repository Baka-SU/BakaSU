package org.bakasu.bakasu.di

import org.bakasu.bakasu.data.companion.BridgeIntents
import org.bakasu.bakasu.data.companion.MobileBridgeIntents
import org.bakasu.bakasu.data.settings.CardAppearanceSettings
import org.bakasu.bakasu.data.settings.MobileCardAppearanceSettings
import org.bakasu.bakasu.data.theme.MonetCompatColorSource
import org.bakasu.bakasu.data.theme.ThemeRepository
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.ui.activity.util.ThemeUtils
import org.bakasu.bakasu.ui.theme.BackgroundManager
import org.bakasu.bakasu.ui.theme.CardConfig
import org.bakasu.bakasu.ui.theme.SharedThemeConfig
import org.bakasu.bakasu.ui.theme.ThemeConfig
import org.bakasu.bakasu.ui.util.Shortcut
import org.bakasu.bakasu.ui.viewmodel.CompanionBridgeViewModel
import org.bakasu.bakasu.ui.viewmodel.ScriptRunViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

private val platformCoreModule = module {
    single { ManagerDevice.MOBILE }
    singleOf(::MobileBridgeIntents) bind BridgeIntents::class
}

private val platformRepositoryModule = module {
    singleOf(::MonetCompatColorSource)
    single { ThemeRepository(get(), get<MonetCompatColorSource>()::seedColor) }
    single { ThemeConfig(get<ThemeRepository>().defaultSeedColor) } bind SharedThemeConfig::class
    singleOf(::CardConfig)
    singleOf(::BackgroundManager)
    singleOf(::MobileCardAppearanceSettings) bind CardAppearanceSettings::class
    singleOf(::ThemeUtils)
    singleOf(::Shortcut)
}

private val platformViewModelModule = module {
    viewModelOf(::CompanionBridgeViewModel)
    viewModel { parameters -> ScriptRunViewModel(parameters[0], get(), get(), get(), get(), get()) }
}

val platformModules = listOf(platformCoreModule, platformRepositoryModule, platformViewModelModule)
