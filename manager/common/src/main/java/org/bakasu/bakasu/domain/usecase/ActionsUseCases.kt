package org.bakasu.bakasu.domain.usecase

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.data.module.actions.ActionsUpdates
import org.bakasu.bakasu.data.module.actions.DeviceCodePrompt
import org.bakasu.bakasu.data.module.actions.actionsPreparationResult
import org.bakasu.bakasu.domain.model.ActionsArtifact
import org.bakasu.bakasu.domain.model.ActionsSource
import org.bakasu.bakasu.domain.model.InstalledModule

class ConfigureActionsSourceUseCase(private val updates: ActionsUpdates) {
    suspend fun source(id: String) = withContext(Dispatchers.IO) { updates.source(id) }
    suspend fun discover(source: ActionsSource) = updates.discover(source)
    suspend fun saveSource(id: String, source: ActionsSource) = updates.saveSource(id, source)
}

class ManageGitHubLoginUseCase(private val updates: ActionsUpdates) {
    fun hasDeviceSignIn() = updates.hasDeviceSignIn()
    suspend fun hasToken() = updates.hasToken()
    suspend fun isDeviceAuth() = updates.isDeviceAuth()
    suspend fun startDeviceSignIn() = updates.startDeviceSignIn()
    suspend fun completeDeviceSignIn(prompt: DeviceCodePrompt) = updates.completeDeviceSignIn(prompt)
    suspend fun setToken(value: String) = updates.setToken(value)
}

class PrepareActionsBuildUseCase(private val updates: ActionsUpdates) {
    suspend fun recentRuns(id: String, source: ActionsSource) = updates.recentRuns(id, source)

    suspend operator fun invoke(
        module: InstalledModule,
        selection: ActionsUpdates.BuildSelection?,
        selected: ActionsArtifact?,
    ) = actionsPreparationResult {
        val candidate = if (selection != null) updates.selectBuild(module, selection) else checkNotNull(selected)
        candidate to updates.prepare(module, candidate)
    }

    fun release(uri: Uri) = updates.releasePrepared(uri)
}
