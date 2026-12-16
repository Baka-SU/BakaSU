package org.bakasu.bakasu.ui.wear

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.first
import org.bakasu.bakasu.Natives
import org.bakasu.bakasu.data.settings.SettingsPlatformRepository
import org.bakasu.bakasu.ui.component.ZipFileDetector
import org.bakasu.bakasu.ui.navigation.LaunchAction
import org.bakasu.bakasu.ui.navigation.resolveLaunchIntent
import org.bakasu.bakasu.ui.wear.screen.module.ModuleInstaller
import org.koin.compose.koinInject

@Composable
fun IntentDispatcher(
    intentChannel: ReceiveChannel<Intent>,
    navigator: Navigator,
    installer: ModuleInstaller,
) {
    val context = LocalContext.current
    val settings = koinInject<SettingsPlatformRepository>()
    val zipFileDetector = koinInject<ZipFileDetector>()
    LaunchedEffect(intentChannel, navigator, installer) {
        for (intent in intentChannel) {
            if (!Natives.isManager) continue
            when (val action = resolveLaunchIntent(context, intent, settings.intentToken, zipFileDetector)) {
                is LaunchAction.InstallModules -> {
                    for ((index, file) in action.zipFileInfos.withIndex()) {
                        if (action.requiresConfirmation) {
                            installer.confirm(file.uri.toString())
                            snapshotFlow { installer.pendingConfirmation }.first { it == null }
                            if (navigator.top !is Route.ModuleInstall) break
                        } else {
                            installer.install(file.uri.toString())
                        }
                        if (index < action.zipFileInfos.lastIndex) {
                            snapshotFlow { navigator.top }.first { it !is Route.ModuleInstall }
                        }
                    }
                }

                is LaunchAction.InstallKernel -> navigator.open(Route.Ak3Install(action.zipFileInfo.uri.toString()))

                is LaunchAction.ExecuteAction -> navigator.open(Route.ModuleAction(action.moduleId))

                is LaunchAction.OpenWebUI -> context.startActivity(WebUIActivity.intent(context, action.moduleId))

                null -> Unit
            }
        }
    }
}
