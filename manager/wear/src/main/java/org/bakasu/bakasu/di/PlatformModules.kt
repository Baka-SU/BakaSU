package org.bakasu.bakasu.di

import android.content.Intent
import org.bakasu.bakasu.data.companion.BridgeIntents
import org.bakasu.bakasu.data.file.FileRepository
import org.bakasu.bakasu.data.network.LinkRepository
import org.bakasu.bakasu.data.settings.PreferencesRepository
import org.bakasu.bakasu.data.shortcut.ModuleShortcutRepository
import org.bakasu.bakasu.data.theme.ThemeRepository
import org.bakasu.bakasu.data.theme.resolveThemePrimaryColor
import org.bakasu.bakasu.domain.GetPreferencesUseCase
import org.bakasu.bakasu.domain.GetSearchHistoryUseCase
import org.bakasu.bakasu.domain.OpenExternalLinkUseCase
import org.bakasu.bakasu.domain.SaveSearchHistoryUseCase
import org.bakasu.bakasu.domain.UpdatePreferenceUseCase
import org.bakasu.bakasu.domain.model.ManagerDevice
import org.bakasu.bakasu.domain.usecase.FindModuleUpdateSourceUseCase
import org.bakasu.bakasu.domain.usecase.ResolveInstalledModuleIconUseCase
import org.bakasu.bakasu.ui.MainActivity
import org.bakasu.bakasu.ui.theme.SharedThemeConfig
import org.bakasu.bakasu.ui.viewmodel.DownloadsViewModel
import org.bakasu.bakasu.ui.viewmodel.FileViewModel
import org.bakasu.bakasu.ui.viewmodel.LinkViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleChangelogViewModel
import org.bakasu.bakasu.ui.viewmodel.ModuleDownloadViewModel
import org.bakasu.bakasu.ui.viewmodel.PreferencesViewModel
import org.bakasu.bakasu.ui.viewmodel.SearchViewModel
import org.koin.android.ext.koin.androidApplication
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

private val platformCoreModule = module {
    single { ManagerDevice.WEAR }
    single { BridgeIntents { context -> Intent(context, MainActivity::class.java) } }
}

private val platformRepositoryModule = module {
    single {
        val seedColor = androidApplication().resolveThemePrimaryColor()
        ThemeRepository(get()) { seedColor }
    }
    single { SharedThemeConfig(get<ThemeRepository>().defaultSeedColor) }
    singleOf(::ModuleShortcutRepository)
    singleOf(::FileRepository)
    singleOf(::LinkRepository)
    singleOf(::PreferencesRepository)
}

private val platformUseCaseModule = module {
    factoryOf(::FindModuleUpdateSourceUseCase)
    factoryOf(::OpenExternalLinkUseCase)
    factoryOf(::GetPreferencesUseCase)
    factoryOf(::UpdatePreferenceUseCase)
    factoryOf(::GetSearchHistoryUseCase)
    factoryOf(::SaveSearchHistoryUseCase)
    factoryOf(::ResolveInstalledModuleIconUseCase)
}

private val platformViewModelModule = module {
    viewModelOf(::DownloadsViewModel)
    viewModelOf(::FileViewModel)
    viewModelOf(::LinkViewModel)
    viewModelOf(::PreferencesViewModel)
    viewModelOf(::ModuleDownloadViewModel)
    viewModel { parameters -> SearchViewModel(parameters[0], get(), get()) }
    viewModel { parameters -> ModuleChangelogViewModel(parameters[0], parameters[1], get()) }
}

val platformModules = listOf(platformCoreModule, platformRepositoryModule, platformUseCaseModule, platformViewModelModule)
