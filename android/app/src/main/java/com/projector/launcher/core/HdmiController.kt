package com.projector.launcher.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager

class HdmiController(
    private val context: Context,
    private val appRepository: AppRepository
) {

    fun listHdmiSources(installedApps: List<AppEntry>): List<HdmiSource> {
        val sources = mutableListOf<HdmiSource>()

        val tvInputManager = context.getSystemService(TvInputManager::class.java)
        if (tvInputManager != null) {
            try {
                val hdmiInputs = tvInputManager.tvInputList
                    .filter { it.type == TvInputInfo.TYPE_HDMI }
                    .sortedBy { it.id }

                hdmiInputs.forEachIndexed { index, input ->
                    val label = input.loadLabel(context)?.toString()?.trim()
                        .takeUnless { it.isNullOrEmpty() }
                        ?: "HDMI ${index + 1}"
                    val connected = try {
                        tvInputManager.getInputState(input.id) == TvInputManager.INPUT_STATE_CONNECTED
                    } catch (_: Exception) {
                        false
                    }
                    sources.add(
                        HdmiSource(
                            id = input.id,
                            label = label,
                            isConnected = connected,
                            fallbackPackage = null
                        )
                    )
                }
            } catch (_: Exception) {
                // Some projector firmware exposes a stubbed TvInputManager.
            }
        }

        if (sources.isNotEmpty()) {
            return sources
        }

        // Fallback for Allwinner/Gaimoo projectors exposing HDMI via a dedicated system app.
        val overridePkg = appRepository.getOverrideHdmiPackage()
        if (overridePkg != null && appRepository.getLaunchIntent(overridePkg) != null) {
            sources.add(
                HdmiSource(
                    id = "fallback:$overridePkg",
                    label = "HDMI",
                    isConnected = true,
                    fallbackPackage = overridePkg
                )
            )
            return sources
        }

        val hdmiApps = installedApps.filter { it.category == AppCategory.HDMI }
        for (app in hdmiApps) {
            sources.add(
                HdmiSource(
                    id = "app:${app.packageName}",
                    label = app.label,
                    isConnected = true,
                    fallbackPackage = app.packageName
                )
            )
        }
        return sources
    }

    fun launchHdmi(source: HdmiSource): Boolean {
        val fallbackPkg = source.fallbackPackage
        if (fallbackPkg != null) {
            val intent = appRepository.getLaunchIntent(fallbackPkg) ?: return false
            return startSafely(intent)
        }

        val uri = TvContract.buildChannelUriForPassthroughInput(source.id)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafely(intent)
    }

    private fun startSafely(intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
