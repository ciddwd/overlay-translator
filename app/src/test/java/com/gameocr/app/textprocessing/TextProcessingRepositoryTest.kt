package com.gameocr.app.textprocessing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class TextProcessingRepositoryTest {
    private val sample = TextProcessingConfig(
        preTranslation = TextProcessingStageConfig(
            enabled = true,
            actions = listOf(
                TextProcessingAction.StringReplacement(
                    id = "r1",
                    name = "去掉整行时间戳",
                    rules = listOf(
                        ReplacementRule(id = "a", find = "(?m)^\\d{1,2}:\\d{2}$\\n?", regex = true),
                        ReplacementRule(id = "b", find = "HP", replacement = "生命", caseSensitive = false),
                    ),
                ),
                TextProcessingAction.LuaScript(id = "l1", name = "lua", enabled = false, script = "function process(t) return t end"),
            ),
        ),
        postTranslation = TextProcessingStageConfig(
            enabled = false,
            actions = listOf(
                TextProcessingAction.StringReplacement(
                    id = "r2",
                    name = "统一冷却用词",
                    rules = listOf(ReplacementRule(id = "c", find = "技能冷却", replacement = "冷却时间", exactMatch = true)),
                ),
            ),
        ),
    )

    @Test
    fun codec_tableDriven_roundTripsAndFallsBackSafely() {
        assertEquals(sample, TextProcessingConfigCodec.decode(TextProcessingConfigCodec.encode(sample)))
        assertEquals(TextProcessingConfig(), TextProcessingConfigCodec.decode(TextProcessingConfigCodec.encode(TextProcessingConfig())))
        assertEquals(TextProcessingConfig(), TextProcessingConfigCodec.decode(null))
        assertEquals(TextProcessingConfig(), TextProcessingConfigCodec.decode(""))
        assertEquals(TextProcessingConfig(), TextProcessingConfigCodec.decode("{not json"))
        // Unknown future fields are ignored instead of discarding the configuration.
        val withExtra = TextProcessingConfigCodec.encode(sample).replaceFirst("{", "{\"future\":1,")
        assertEquals(sample, TextProcessingConfigCodec.decode(withExtra))
        // Action type is stored under a stable discriminator.
        val encoded = TextProcessingConfigCodec.encode(sample)
        assert("\"type\":\"replace\"" in encoded && "\"type\":\"lua\"" in encoded)
    }

    @Test
    fun repository_restoresConfigurationAfterRestart() = runBlocking {
        val dir = Files.createTempDirectory("text-processing").toFile()
        val file = File(dir, "text_processing.preferences_pb")
        try {
            val firstScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val first = TextProcessingRepository(PreferenceDataStoreFactory.create(scope = firstScope) { file })
            assertEquals(TextProcessingConfig(), first.current())
            first.update { sample }
            first.update { it.withStage(TextProcessingStage.POST_TRANSLATION) { stage -> stage.copy(enabled = true) } }
            firstScope.coroutineContext[Job]!!.cancelAndJoin()

            // A new DataStore on the same file simulates the process restarting.
            val secondScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val second = TextProcessingRepository(PreferenceDataStoreFactory.create(scope = secondScope) { file })
            val restored = second.current()
            assertEquals(sample.preTranslation, restored.preTranslation)
            assertEquals(true, restored.postTranslation.enabled)
            assertEquals(sample.postTranslation.actions, restored.postTranslation.actions)
            secondScope.coroutineContext[Job]!!.cancelAndJoin()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun encodingMigrationPreservesActionsAndDeletion() = runBlocking {
        val dir = Files.createTempDirectory("encoding").toFile()
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(dir, "config.preferences_pb") }
            TextProcessingRepository(store).update { sample }
            val base = BuiltinEncoding.BASE64.action("base", true)
            val unicode = BuiltinEncoding.UNICODE.action("unicode", false)
            val repo = TextProcessingRepository(store) { listOf(base, unicode) }
            val actions = repo.current().preTranslation.actions
            assertEquals(sample.preTranslation.actions + listOf(base, unicode), actions)
            val swapped = BuiltinEncoding.toggle(actions, unicode.id, true)
            assertEquals(sample.preTranslation.actions + listOf(base.copy(enabled = false), unicode.copy(enabled = true)), swapped)
            repo.update { it.copy(preTranslation = it.preTranslation.copy(actions = swapped.dropLast(1))) }
            val reopened = TextProcessingRepository(store) { error("must not reinitialize") }
            assertEquals(swapped.dropLast(1), reopened.current().preTranslation.actions)
            assertEquals(sample.postTranslation, reopened.current().postTranslation)
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
            dir.deleteRecursively()
        }
    }

    @Test
    fun stageCounts_tableDriven() {
        assertEquals(1, sample.preTranslation.activeActionCount)
        assertEquals(0, sample.postTranslation.activeActionCount)
        assertEquals(true, sample.preTranslation.isActive)
        assertEquals(false, sample.postTranslation.isActive)
        assertEquals(false, TextProcessingStageConfig().isActive)
        assertEquals(sample.preTranslation, sample.stage(TextProcessingStage.PRE_TRANSLATION))
        assertEquals(sample.postTranslation, sample.stage(TextProcessingStage.POST_TRANSLATION))
    }
}
