package com.gameocr.app.asr

import android.content.Context
import com.gameocr.app.R
import com.gameocr.app.data.AsrCloudConnections
import com.gameocr.app.data.appString
import com.gameocr.app.translate.OpenAiModelListClient
import com.gameocr.app.translate.OpenAiModelListHttpException
import com.gameocr.app.translate.TestResult
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class OpenAiAsrModelTester @Inject constructor(
    private val modelListClient: OpenAiModelListClient,
    @ApplicationContext private val context: Context,
) {
    /** List models using the current speech form draft, without saving or probing chat. */
    suspend fun fetch(connection: AsrCloudConnections, timeoutSeconds: Int): TestResult {
        if (connection.openAiApiKey.isBlank()) {
            return TestResult(false, context.appString(R.string.err_openai_no_api_key))
        }
        val url = OpenAiAsrProtocol.modelsEndpoint(connection.openAiBaseUrl, connection.openAiTransport)
            ?: return TestResult(false, IllegalArgumentException::class.java.simpleName)
        return try {
            val models = modelListClient.fetch(url, connection.openAiApiKey, timeoutSeconds)
            TestResult(
                true,
                context.appString(R.string.settings_test_ok_openai_models_format, models.size),
                models = models,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            TestResult(false, if (error is OpenAiModelListHttpException) "HTTP ${error.status}" else error.javaClass.simpleName)
        }
    }
}
