package com.nuvio.app.features.livetv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.nuvio.app.features.livetv.data.GuideFiles
import com.nuvio.app.features.livetv.data.LiveTvDirs
import com.nuvio.app.features.livetv.data.LiveTvFiles
import java.awt.FileDialog
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberGuideFilePicker(onResult: (Result<String?>) -> Unit): () -> Unit {
    val callback = rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    return {
        scope.launch {
            callback.value(runCatching {
                if (GraphicsEnvironment.isHeadless()) throw BackupFilePickerUnavailable()
                val dialog = FileDialog(Frame.getFrames().firstOrNull { it.isActive }, "Import TV guide", FileDialog.LOAD)
                val file = try {
                    dialog.isVisible = true
                    dialog.files.firstOrNull()
                } finally {
                    dialog.dispose()
                } ?: return@runCatching null
                withContext(Dispatchers.IO) {
                    val id = UUID.randomUUID().toString().replace("-", "").take(24)
                    val valid = file.inputStream().use { input ->
                        LiveTvFiles.storeGuideFile(input, LiveTvDirs.EPG, GuideFiles.pendingName(id), GuideFiles.MAX_BYTES)
                    }
                    require(valid) { "The file isn't a readable XMLTV guide" }
                    GuideFiles.SCHEME + id
                }
            })
        }
    }
}
