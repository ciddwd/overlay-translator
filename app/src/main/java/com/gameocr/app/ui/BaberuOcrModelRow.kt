package com.gameocr.app.ui

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.gameocr.app.R
import com.gameocr.app.download.ModelDownloadSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BaberuOcrModelRow(
    viewModel: SettingsViewModel,
    requestModelDownload: (String, () -> Unit) -> Unit,
    backgroundDownloadActive: Boolean,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val name = stringResource(R.string.settings_baberu_ocr_name)
    var modelState by remember { mutableStateOf<Pair<com.gameocr.app.download.ModelReadiness, Boolean>?>(null) }
    var processing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        modelState = withContext(Dispatchers.IO) { viewModel.baberuOcrModelState() }
    }

    LaunchedEffect(backgroundDownloadActive) {
        refresh()
    }

    fun manageModels(operation: suspend () -> Unit) {
        if (processing || backgroundDownloadActive) return
        processing = true
        status = null
        scope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                status = context.getString(R.string.settings_baberu_ocr_action_failed, error.message.orEmpty())
            } finally {
                processing = false
                refresh()
            }
        }
    }

    val (artifact, ready) = modelState ?: return
    val modelStatus = status ?: when {
        ready -> stringResource(
            R.string.settings_baberu_ocr_ready,
            Formatter.formatFileSize(context, artifact.totalBytes),
        )
        artifact.installed -> stringResource(R.string.settings_baberu_ocr_detector_missing)
        else -> stringResource(R.string.settings_baberu_ocr_download_hint)
    }
    MangaOcrSection(
        status = modelStatus,
        downloading = processing || backgroundDownloadActive,
        modelReady = ready,
        upgradeAvailable = artifact.upgradeAvailable,
        modelName = name,
        supportedLanguages = OcrLanguageList(3, R.string.baberu_ocr_languages),
        onDownload = {
            requestModelDownload(name) {
                manageModels {
                    viewModel.downloadModels(
                        specs = listOf(ModelDownloadSpec.baberuOcr()),
                        onProgress = { status = it },
                    )
                    status = null
                }
            }
        },
        onImport = { files: List<Uri> ->
            manageModels {
                if (viewModel.importBaberuOcrModels(files) == 0) {
                    status = context.getString(R.string.settings_baberu_ocr_no_import)
                }
            }
        },
        onDelete = { manageModels { viewModel.deleteBaberuOcrModels() } },
    )
}
