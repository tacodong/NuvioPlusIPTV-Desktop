package com.nuvio.app.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.nuvio.app.core.network.NetworkSpeedResult
import com.nuvio.app.core.network.SpeedTestStage
import com.nuvio.app.core.network.runNetworkSpeedTest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
internal fun NetworkSpeedTestSettings(isTablet: Boolean) {
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var stage by remember { mutableStateOf<SpeedTestStage?>(null) }
    var result by remember { mutableStateOf<NetworkSpeedResult?>(null) }
    var failed by remember { mutableStateOf(false) }
    val status = when (stage) {
        SpeedTestStage.Latency -> stringResource(Res.string.settings_speed_test_latency)
        SpeedTestStage.Download -> stringResource(Res.string.settings_speed_test_download)
        null -> result?.let {
            val hundredths = (it.downloadMbps * 100).roundToInt()
            val display = "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
            stringResource(Res.string.settings_speed_test_result, it.latencyMs.toString(), display)
        } ?: if (failed) stringResource(Res.string.settings_speed_test_failed)
            else stringResource(Res.string.settings_speed_test_description)
    }
    SettingsSection(title = stringResource(Res.string.settings_speed_test_network), isTablet = isTablet) {
        SettingsGroup(isTablet = isTablet) {
            SettingsNavigationRow(
                title = stringResource(if (stage == null) Res.string.settings_speed_test_start else Res.string.settings_speed_test_cancel),
                description = status,
                isTablet = isTablet,
                onClick = {
                    if (job?.isActive == true) {
                        job?.cancel()
                    } else {
                        result = null
                        failed = false
                        job = scope.launch {
                            try {
                                result = runNetworkSpeedTest { stage = it }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                failed = true
                            } finally {
                                stage = null
                            }
                        }
                    }
                },
            )
        }
    }
}
