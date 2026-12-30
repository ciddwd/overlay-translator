package com.gameocr.app.ocr

import android.content.Context
import com.gameocr.app.data.appString
import com.gameocr.app.BuildConfig
import com.gameocr.app.R
import com.gameocr.app.data.LlmMirrorChoice
import com.gameocr.app.data.SettingsRepository
import com.gameocr.app.download.ModelFileDownloader
import com.gameocr.app.download.ModelDownloadWorkPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * l0wgear/manga-ocr-2025-onnx 模型按需下载器。
 *
 * 7 个文件下载到 `<filesDir>/models/manga_ocr/`：
 *  - encoder_model.onnx  (~22MB)
 *  - decoder_model.onnx  (~118MB)
 *  - vocab.txt           (~24KB)  6144 行，行号即 token id
 *  - config.json / generation_config.json / preprocessor_config.json / special_tokens_map.json
 *
 * 下载源沿用用户配置；文件传输、续传校验及安装由 ModelFileDownloader 统一处理。
 *
 * The same download also fetches the int8 draft decoder used for speculative decoding
 * (ciddwd/manga-ocr-2025-decoder-int8-pc, pinned to one commit and checked by SHA-256). It only
 * speeds decoding up, so it is optional: installs without it, or whose download of it fails,
 * still count as installed and decode with the FP32 decoder alone.
 */
@Singleton
class MangaOcrModelInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloader: ModelFileDownloader,
    private val settingsRepository: SettingsRepository
) {

    val modelsDir: File by lazy { File(context.filesDir, "models/manga_ocr").apply { mkdirs() } }

    data class InstalledFiles(
        val encoder: File,
        val decoder: File,
        val vocab: File,
        val config: File,
        val generationConfig: File,
        val preprocessorConfig: File,
        val specialTokensMap: File,
        /** The optional int8 draft decoder, when installed. */
        val draftDecoder: File? = null,
    ) {
        val totalBytes: Long
            get() = listOfNotNull(
                encoder, decoder, vocab, config, generationConfig, preprocessorConfig, specialTokensMap, draftDecoder,
            ).sumOf(File::length)
    }

    fun checkInstalled(): InstalledFiles? {
        val files = REQUIRED_FILES.map { File(modelsDir, it) }
        REQUIRED_FILES.zip(files).forEach { (name, file) ->
            val validationError = validateModelFile(name, file)
            if (validationError != null) {
                if (file.exists()) Timber.w("Invalid manga-ocr model $name: $validationError")
                return null
            }
        }
        return InstalledFiles(
            encoder = files[0],
            decoder = files[1],
            vocab = files[2],
            config = files[3],
            generationConfig = files[4],
            preprocessorConfig = files[5],
            specialTokensMap = files[6],
            draftDecoder = installedDraftDecoder(),
        )
    }

    /** The int8 draft decoder when it is installed; a cheap check (size and header only). */
    fun installedDraftDecoder(): File? =
        File(modelsDir, FILE_DRAFT_DECODER).takeIf { validateModelFile(FILE_DRAFT_DECODER, it) == null }

    data class Progress(
        val file: String,
        val mirror: String,
        val downloaded: Long,
        val total: Long,
        val done: Boolean,
        val error: String? = null
    )

    internal suspend fun downloadProbeUrl(): String {
        val settings = settingsRepository.get()
        val legacyMirror = settings.mangaOcrModelMirrorUrl.trim().takeIf { it.isNotBlank() }
        val networkMirror = settings.localLlmMirrorUrl
            .trim()
            .takeIf { settings.localLlmMirror == LlmMirrorChoice.CUSTOM && it.isNotBlank() }
        return urlsFor(
            userMirror = legacyMirror ?: networkMirror,
            file = FILE_CONFIG,
            choice = settings.localLlmMirror,
        ).first()
    }

    /**
     * 下载 7 个文件，单文件失败 → 整体抛错（与 paddle 一致）。
     *
     * 保留最后一次真实异常，不将文件错误或 HTTP 状态统一归为网络不可达。
     */
    fun downloadAll(): Flow<Progress> = channelFlow {
        val settings = settingsRepository.get()
        val legacyMirror = settings.mangaOcrModelMirrorUrl.trim().takeIf { it.isNotBlank() }
        val networkMirror = settings.localLlmMirrorUrl
            .trim()
            .takeIf { settings.localLlmMirror == LlmMirrorChoice.CUSTOM && it.isNotBlank() }
        val userMirror = legacyMirror ?: networkMirror

        // Builds that never decode speculatively must not download the unused draft decoder.
        val optionalFiles = if (BuildConfig.MANGA_OCR_SPECULATIVE) OPTIONAL_FILES else emptyList()
        for (name in REQUIRED_FILES + optionalFiles) {
            val dest = File(modelsDir, name)
            if (validateModelFile(name, dest) == null) {
                send(Progress(name, "(already installed)", dest.length(), dest.length(), true))
                continue
            }
            val urls = urlsFor(userMirror, name, settings.localLlmMirror)
            var ok = false
            var lastErr: Exception? = null
            for (url in urls) {
                val mirror = url.substringAfter("//").substringBefore("/")
                try {
                    downloadOne(url, dest, channel, name, mirror)
                    ok = true
                    send(Progress(name, mirror, dest.length(), dest.length(), true))
                    break
                } catch (t: Exception) {
                    if (t is CancellationException) throw t
                    lastErr = t
                    if (!ModelDownloadWorkPolicy.mayTryAnotherSource(t)) break
                    Timber.w(t, "manga-ocr 镜像失败: $url")
                }
            }
            if (ok) continue
            if (name in OPTIONAL_FILES) {
                // OCR works without it; it only loses the speculative speed-up.
                Timber.w(lastErr, "manga-ocr optional $name unavailable; decoding stays FP32-only")
                continue
            }
            throw lastErr ?: IllegalArgumentException("Model download source is empty")
        }
    }.flowOn(Dispatchers.IO)

    private fun urlsFor(userMirror: String?, file: String): List<String> {
        val list = mutableListOf<String>()
        if (userMirror != null) list += ensureSlash(userMirror) + file
        // 唯一公开源：huggingface.co 原站。hf-mirror 实测 308 不代理。
        list += "https://huggingface.co/$HF_REPO/resolve/main/$file"
        return list
    }

    private suspend fun downloadOne(
        url: String,
        dest: File,
        channel: SendChannel<Progress>,
        name: String,
        mirror: String,
    ) {
        downloader.download(url, dest, { validateInstalledContent(name, it) }) { downloaded, total ->
            channel.trySend(Progress(name, mirror, downloaded, total, false))
        }
    }

    fun deleteAll() {
        modelsDir.listFiles()?.forEach { it.delete() }
    }

    /**
     * 从用户选的本地文件 Uri 导入模型。按文件名精确匹配 7 个目标——manga-ocr 的文件命名
     * 都是标准 HF transformer 导出，没有歧义（不像 paddle 要 fuzzy match det/rec/keys）。
     *
     * 返回成功导入的文件数。未识别的文件名直接跳过（用户多选无害）。
     */
    suspend fun importFromLocal(uris: List<android.net.Uri>): Int = kotlinx.coroutines.withContext(Dispatchers.IO) {
        var imported = 0
        for (uri in uris) {
            val name = queryDisplayName(uri) ?: continue
            val target = (REQUIRED_FILES + OPTIONAL_FILES).firstOrNull { it == name } ?: continue
            val dest = File(modelsDir, target)
            val tmp = File(modelsDir, "$target.tmp")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output)
                    }
                }
                val validationError = validateInstalledContent(target, tmp)
                if (validationError != null) {
                    throw RuntimeException("invalid manga-ocr model $name: $validationError")
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    throw RuntimeException(
                        context.appString(R.string.err_manga_ocr_rename_failed_format, tmp.name, dest.name)
                    )
                }
                imported++
                Timber.i("manga-ocr imported $name → $target")
            } catch (t: Throwable) {
                tmp.delete()
                Timber.w(t, "manga-ocr import failed: $name")
            }
        }
        imported
    }

    private fun queryDisplayName(uri: android.net.Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun ensureSlash(url: String): String = if (url.endsWith("/")) url else "$url/"

    companion object {
        const val HF_REPO = "l0wgear/manga-ocr-2025-onnx"

        const val FILE_ENCODER = "encoder_model.onnx"
        const val FILE_DECODER = "decoder_model.onnx"
        const val FILE_VOCAB = "vocab.txt"
        const val FILE_CONFIG = "config.json"
        const val FILE_GEN_CONFIG = "generation_config.json"
        const val FILE_PREPROC_CONFIG = "preprocessor_config.json"
        const val FILE_SPECIAL_TOKENS = "special_tokens_map.json"

        /** Int8 draft decoder for speculative decoding; see the class comment. */
        const val FILE_DRAFT_DECODER = "decoder_model.int8_pc.onnx"
        const val DRAFT_HF_REPO = "ciddwd/manga-ocr-2025-decoder-int8-pc"
        /** Pinned so the SHA-256 below always describes what the URL serves. */
        const val DRAFT_REVISION = "ae361bd2dcd5b353a0f33d4f2c68f90d4899f8d7"
        const val DRAFT_SHA256 = "7648719ca8870795b584819f190c102b8042567bc8a9db6103b4693a6a1b1c83"
        const val DRAFT_BYTES = 45_275_652L

        /** 7 个必装文件，按"重要性/大小"排序，下载顺序也是这个——失败时大文件已下完不浪费。 */
        val REQUIRED_FILES = listOf(
            FILE_ENCODER, FILE_DECODER, FILE_VOCAB,
            FILE_CONFIG, FILE_GEN_CONFIG, FILE_PREPROC_CONFIG, FILE_SPECIAL_TOKENS
        )

        /** Downloaded after the required files; never required for an install to count. */
        val OPTIONAL_FILES = listOf(FILE_DRAFT_DECODER)

        internal fun urlsFor(userMirror: String?, file: String, choice: LlmMirrorChoice): List<String> {
            if (file == FILE_DRAFT_DECODER) {
                // A custom mirror serves the l0wgear repository layout, not this separate repository.
                val official = "https://huggingface.co/$DRAFT_HF_REPO/resolve/$DRAFT_REVISION/$file"
                val mirror = "https://hf-mirror.com/$DRAFT_HF_REPO/resolve/$DRAFT_REVISION/$file"
                return if (choice == LlmMirrorChoice.HF_MIRROR) listOf(mirror, official) else listOf(official, mirror)
            }
            val list = mutableListOf<String>()
            if (userMirror != null) list += ensureSlash(userMirror) + file
            list += when (choice) {
                LlmMirrorChoice.HF_MIRROR -> listOf(hfMirrorUrl(file), officialUrl(file))
                LlmMirrorChoice.HF_OFFICIAL -> listOf(officialUrl(file), hfMirrorUrl(file))
                LlmMirrorChoice.CUSTOM -> listOf(officialUrl(file))
            }
            return list.distinct()
        }

        private fun officialUrl(file: String): String =
            "https://huggingface.co/$HF_REPO/resolve/main/$file"

        private fun hfMirrorUrl(file: String): String =
            "https://hf-mirror.com/$HF_REPO/resolve/main/$file"

        private fun ensureSlash(url: String): String = if (url.endsWith("/")) url else "$url/"

        private const val MIN_ENCODER_BYTES = 10 * 1024 * 1024L
        private const val MIN_DECODER_BYTES = 50 * 1024 * 1024L
        private const val MIN_VOCAB_BYTES = 1024L
        private const val MIN_JSON_BYTES = 2L

        private enum class ModelFileKind { ONNX, VOCAB, JSON }

        private data class ModelFileSpec(
            val minBytes: Long,
            val kind: ModelFileKind,
            /** When set, the file must be exactly this long and, once downloaded or imported, match [sha256]. */
            val exactBytes: Long? = null,
            val sha256: String? = null,
        )

        private val FILE_SPECS = mapOf(
            FILE_ENCODER to ModelFileSpec(MIN_ENCODER_BYTES, ModelFileKind.ONNX),
            FILE_DECODER to ModelFileSpec(MIN_DECODER_BYTES, ModelFileKind.ONNX),
            FILE_VOCAB to ModelFileSpec(MIN_VOCAB_BYTES, ModelFileKind.VOCAB),
            FILE_CONFIG to ModelFileSpec(MIN_JSON_BYTES, ModelFileKind.JSON),
            FILE_GEN_CONFIG to ModelFileSpec(MIN_JSON_BYTES, ModelFileKind.JSON),
            FILE_PREPROC_CONFIG to ModelFileSpec(MIN_JSON_BYTES, ModelFileKind.JSON),
            FILE_SPECIAL_TOKENS to ModelFileSpec(MIN_JSON_BYTES, ModelFileKind.JSON),
            FILE_DRAFT_DECODER to ModelFileSpec(DRAFT_BYTES, ModelFileKind.ONNX, DRAFT_BYTES, DRAFT_SHA256),
        )

        /**
         * Cheap check used whenever installed files are inspected. A SHA-256 is verified only by
         * [validateInstalledContent], when a file is downloaded or imported.
         */
        internal fun validateModelFile(name: String, file: File): String? {
            val spec = FILE_SPECS[name] ?: return "unexpected file: $name"
            if (!file.exists() || !file.isFile) return "missing"
            val length = file.length()
            if (length < spec.minBytes) {
                return "too small: $length bytes, expected at least ${spec.minBytes} bytes"
            }
            if (spec.exactBytes != null && length != spec.exactBytes) {
                return "unexpected size: $length bytes, expected ${spec.exactBytes} bytes"
            }
            return when (spec.kind) {
                ModelFileKind.ONNX -> validateOnnxFile(file)
                ModelFileKind.VOCAB -> validateVocabFile(file)
                ModelFileKind.JSON -> validateJsonFile(file)
            }
        }

        /** [validateModelFile] plus the pinned SHA-256, for content about to be installed. */
        internal fun validateInstalledContent(name: String, file: File): String? {
            validateModelFile(name, file)?.let { return it }
            val expected = FILE_SPECS.getValue(name).sha256 ?: return null
            val actual = sha256(file)
            return if (actual == expected) null else "SHA-256 mismatch: $actual"
        }

        private fun sha256(file: File): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("cancelled")
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun validateOnnxFile(file: File): String? {
            return if (looksLikeTextError(file)) "looks like error response" else null
        }

        private fun validateVocabFile(file: File): String? {
            // The four required special tokens are at the start; never allocate an unbounded line.
            val lines = runCatching {
                val header = ByteArray(256)
                val count = file.inputStream().use { it.read(header) }
                String(header, 0, count.coerceAtLeast(0), Charsets.UTF_8).lineSequence().take(4).toList()
            }
                .getOrElse { return "unreadable: ${it.message}" }
            if (lines.size < 4) return "vocab too short"
            if (lines[0] != "[PAD]" || lines[2] != "[CLS]" || lines[3] != "[SEP]") {
                return "vocab special tokens mismatch"
            }
            return null
        }

        private fun validateJsonFile(file: File): String? {
            // Keep the existing envelope validation without materializing a possibly huge response.
            var first: Char? = null
            var last: Char? = null
            try {
                file.reader(Charsets.UTF_8).use { input ->
                    val chunk = CharArray(4096)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("cancelled")
                        val count = input.read(chunk)
                        if (count < 0) break
                        for (index in 0 until count) if (!chunk[index].isWhitespace()) {
                            if (first == null) first = chunk[index]
                            last = chunk[index]
                        }
                    }
                }
            } catch (error: java.io.InterruptedIOException) {
                throw error
            } catch (error: java.io.IOException) {
                return "unreadable: ${error.message}"
            }
            return if (first == '{' && last == '}') null else "invalid json object"
        }

        private fun looksLikeTextError(file: File): Boolean {
            val header = ByteArray(256)
            val read = RandomAccessFile(file, "r").use { it.read(header) }
            if (read <= 0) return true
            val text = String(header, 0, read, StandardCharsets.UTF_8).trimStart().lowercase()
            return text.startsWith("<!doctype") ||
                text.startsWith("<html") ||
                text.startsWith("{") ||
                text.startsWith("<?xml") ||
                text.startsWith("version https://git-lfs")
        }
    }
}
