package com.projector.launcher.core.update

import java.io.File

data class UpdateConfig(
    val owner: String,
    val repo: String,
    val allowPrerelease: Boolean = false
) {
    val isConfigured: Boolean
        get() = owner.isNotBlank() && repo.isNotBlank()
}

data class ReleaseInfo(
    val version: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val sha256: String? = null
)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object NotConfigured : UpdateState()
    data object Offline : UpdateState()
    data object Checking : UpdateState()
    data class UpToDate(val currentVersion: String) : UpdateState()
    data class Available(val release: ReleaseInfo) : UpdateState()
    data class Downloading(val release: ReleaseInfo, val progressPercent: Int) : UpdateState()
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateState()
    data class Error(val message: String) : UpdateState()
}
