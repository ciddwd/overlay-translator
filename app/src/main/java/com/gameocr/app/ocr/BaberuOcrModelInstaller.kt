package com.gameocr.app.ocr

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gameocr.app.data.PaddleModelVersion
import com.gameocr.app.download.ModelFileDownloader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class BaberuOcrModelInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloader: ModelFileDownloader,
) {
    private val directory = File(context.filesDir, "baberu-ocr/v1.2")

    private val mutex = Mutex()

    internal data class Progress(val file: String, val downloaded: Long, val total: Long, val done: Boolean)

    internal data class Installed(val directory: File, val vision: String, val totalBytes: Long) {
        val upgradeAvailable get() = vision == INT4
    }

    internal fun checkInstalled(): Installed? = inspect(directory)

    internal fun download() = channelFlow {
        mutex.withLock {
            directory.mkdirs()
            for (spec in downloads) {
                val destination = File(directory, spec.name)
                if (destination.length() != spec.bytes) {
                    downloader.download(
                        spec.url,
                        destination,
                        { file -> spec.validationError(file) },
                    ) { downloaded, _ ->
                        trySend(Progress(spec.name, downloaded, spec.bytes, false))
                    }
                }
                send(Progress(spec.name, spec.bytes, spec.bytes, true))
            }
        }
    }.flowOn(Dispatchers.IO)

    internal suspend fun importFiles(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val resolver = context.contentResolver
            directory.mkdirs()
            var imported = 0
            for (uri in uris) {
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                val spec = importable.firstOrNull { it.name == name } ?: continue
                val staged = File.createTempFile("baberu-import-", ".tmp", directory)
                try {
                    checkNotNull(resolver.openInputStream(uri)).use { input ->
                        staged.outputStream().use { output -> input.copyTo(output) }
                    }
                    spec.validationError(staged)?.let { error(it) }
                    Files.move(
                        staged.toPath(), File(directory, spec.name).toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
                    )
                    imported++
                } finally {
                    staged.delete()
                }
            }
            imported
        }
    }

    internal suspend fun deleteFiles() = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory.listFiles().orEmpty().forEach { file -> Files.deleteIfExists(file.toPath()) }
        }
    }
    private data class ModelFile(val path: String, val bytes: Long, val sha256: String, val source: String = SOURCE) {
        val name: String get() = path.substringAfterLast('/')
        val url: String get() = "$source/$path"

        fun validationError(file: File): String? =
            if (file.length() == bytes && ModelFileDownloader.sha256(file) == sha256) null
            else "Baberu OCR model file failed verification: $name"
    }

    companion object {
        internal val detectorVersion = PaddleModelVersion.V6_SMALL
        private const val SOURCE =
            "https://huggingface.co/genshiai-daichi/baberu-ocr/resolve/b9868433dbda3ed9ba1357d008599ff4ada873d5"
        private const val INT8_SOURCE =
            "https://huggingface.co/ciddwd/baberu-ocr-v1.2-vision-int8-pc/resolve/bbb2d06aa3f8e69d758dffa573668ed308e36235"
        internal const val INT4 = "vision_int4.onnx"
        internal const val INT8 = "vision_int8.onnx"
        internal const val PREFILL = "decoder_prefill_int8.onnx"
        internal const val STEP = "decoder_step_int8.onnx"
        internal const val VOCAB = "vocab.json"

        private val int4 = ModelFile("onnx/$INT4", 52_293_486, "1967ecef502e4c1e1e7c512ea0a2e06396b39ded87a8a9cc77bd7db2e981a361")
        private val int8 = ModelFile(
            INT8, 89_440_239, "e6f4cee97f69364a6732f78bb4ad033c40548fd0fa9986416e0a4bb1db3cb1c3",
            INT8_SOURCE,
        )
        private val shared = listOf(
            ModelFile("onnx/$PREFILL", 35_133_596, "187a59cb61d3870f1f97c9eb027eb34ff19d023fba801cda113a13870be0b724"),
            ModelFile("onnx/$STEP", 34_715_466, "46640b0b3db77f0f0eef660bbe5dc9126a5e0fb49eb2786b2edba7b0371d9769"),
            ModelFile("tokenizer/$VOCAB", 130_761, "681de4eb83154a397af49e2ddae4705041b12a22e16fe00860b829e889e5f47c"),
        )
        private val importable = shared + listOf(int8, int4)
        private val downloads = listOf(int8) + shared
        internal val downloadProbeUrl = downloads.first().url

        internal fun inspect(directory: File): Installed? {
            fun present(spec: ModelFile) = File(directory, spec.name).length() == spec.bytes
            if (!shared.all(::present)) return null
            val vision = when {
                present(int8) -> int8
                present(int4) -> int4
                else -> return null
            }
            return Installed(directory, vision.name, importable.filter(::present).sumOf { it.bytes })
        }
    }
}
