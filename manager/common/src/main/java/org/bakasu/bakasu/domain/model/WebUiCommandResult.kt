package org.bakasu.bakasu.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class WebUiCommandResult(
    val code: Int,
    val stdout: String,
    val stderr: String,
)
