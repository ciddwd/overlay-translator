package com.gameocr.app.ui

import com.gameocr.app.textprocessing.BuiltinEncoding
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gameocr.app.textprocessing.LuaRunResult
import com.gameocr.app.textprocessing.ProcessingOutcome
import com.gameocr.app.textprocessing.ReplacementRule
import com.gameocr.app.textprocessing.TextProcessingAction
import com.gameocr.app.textprocessing.TextProcessingConfig
import com.gameocr.app.textprocessing.TextProcessingDiagnostics
import com.gameocr.app.textprocessing.TextProcessingListEdits
import com.gameocr.app.textprocessing.TextProcessingRepository
import com.gameocr.app.textprocessing.TextProcessingStage
import com.gameocr.app.textprocessing.TextProcessor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class TextProcessingViewModel @Inject constructor(
    private val repository: TextProcessingRepository,
    private val processor: TextProcessor,
    private val diagnostics: TextProcessingDiagnostics,
) : ViewModel() {
    /** Null until the stored configuration has loaded, so switches never flash a default. */
    val config: StateFlow<TextProcessingConfig?> =
        repository.config.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setStageEnabled(stage: TextProcessingStage, enabled: Boolean) = edit(stage) {
        it.copy(enabled = enabled)
    }

    fun setActionEnabled(stage: TextProcessingStage, actionId: String, enabled: Boolean) = edit(stage) { config ->
        config.copy(actions = BuiltinEncoding.toggle(config.actions, actionId, enabled))
    }

    fun moveAction(stage: TextProcessingStage, from: Int, to: Int) = edit(stage) {
        it.copy(actions = TextProcessingListEdits.move(it.actions, from, to))
    }

    fun deleteAction(stage: TextProcessingStage, actionId: String) = edit(stage) { config ->
        config.copy(actions = config.actions.filterNot { it.id == actionId })
    }

    fun saveAction(stage: TextProcessingStage, action: TextProcessingAction) = edit(stage) {
        it.copy(actions = TextProcessingListEdits.upsert(it.actions, action))
    }

    suspend fun previewReplacement(rules: List<ReplacementRule>, input: String): ProcessingOutcome =
        processor.previewReplacement(rules, input)

    suspend fun testLua(script: String, input: String): LuaRunResult = processor.testLua(script, input)

    fun lastLuaFailure(actionId: String): LuaRunResult.Failure? = diagnostics.lastLuaFailure(actionId)

    private fun edit(
        stage: TextProcessingStage,
        transform: (com.gameocr.app.textprocessing.TextProcessingStageConfig) -> com.gameocr.app.textprocessing.TextProcessingStageConfig,
    ) {
        viewModelScope.launch { repository.update { it.withStage(stage, transform) } }
    }
}
