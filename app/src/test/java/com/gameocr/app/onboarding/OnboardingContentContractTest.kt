package com.gameocr.app.onboarding

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingContentContractTest {

    @Test
    fun japaneseMangaOfflineSummary_showsOnlyUserLevelModelsAcrossLocales() {
        data class Case(
            val path: String,
            val expected: String,
        )

        listOf(
            Case(
                path = "src/main/res/values/strings.xml",
                expected = "Manga OCR + Sakura",
            ),
            Case(
                path = "src/main/res/values-zh-rCN/strings.xml",
                expected = "日漫 OCR + Sakura",
            ),
        ).forEach { case ->
            val actual = stringResources(sourceFile(case.path))["onboarding_summary_manga_offline"].orEmpty()
            assertEquals(case.path, case.expected, actual)
            assertTrue("${case.path}: internal detector must remain hidden", !actual.contains("PP-OCRv6"))
        }
    }

    @Test
    fun welcomeStep_isStandaloneAndAppearsBeforeTheLanguageStep() {
        val source = sourceFile(
            "src/main/java/com/gameocr/app/onboarding/OnboardingScreen.kt"
        ).readText()
        val welcomePage = source
            .substringAfter("private fun WelcomePage()")
            .substringBefore("private fun SourceLanguagePage(")
        val sourcePage = source
            .substringAfter("private fun SourceLanguagePage(")
            .substringBefore("private fun TargetLanguagePage(")

        data class Marker(val name: String, val value: String)
        val welcomeMarkers = listOf(
            Marker("app icon background", "R.drawable.ic_launcher_background"),
            Marker("app icon foreground", "R.drawable.ic_launcher_foreground"),
            Marker("welcome title", "R.string.onboarding_welcome_title"),
            Marker("welcome body", "R.string.onboarding_welcome_body"),
            Marker("open source title", "R.string.onboarding_open_source_title"),
            Marker("open source body", "R.string.onboarding_open_source_body"),
            Marker("third-party service note", "R.string.onboarding_open_source_service_note"),
        )
        welcomeMarkers.forEach { marker ->
            assertTrue("${marker.name} is missing", welcomePage.contains(marker.value))
            assertTrue(
                "${marker.name} must not share the language page",
                !sourcePage.contains(marker.value),
            )
        }
        assertTrue(
            "welcome page must use the app icon instead of the generic language icon",
            !welcomePage.contains("Icons.Default.Language"),
        )
        assertTrue(
            "source language question is missing",
            sourcePage.contains("R.string.onboarding_source_title"),
        )
    }

    @Test
    fun recommendedModelsStep_isUserFacingAcrossSupportedLocales() {
        data class Case(
            val path: String,
            val expectedTitle: String,
            val expectedBody: String,
            val expectedDownload: String,
        )
        val cases = listOf(
            Case(
                path = "src/main/res/values/strings.xml",
                expectedTitle = "Prepare offline models",
                expectedBody = "These models were selected for your languages and usage. " +
                    "Download everything you need in one step.",
                expectedDownload = "Download required models",
            ),
            Case(
                path = "src/main/res/values-zh-rCN/strings.xml",
                expectedTitle = "准备离线模型",
                expectedBody = "已根据你的语言和用途选择以下模型，可在这一步一次完成下载。",
                expectedDownload = "下载所需模型",
            ),
        )

        cases.forEach { case ->
            val strings = stringResources(sourceFile(case.path))
            assertEquals(case.path, case.expectedTitle, strings["onboarding_recommended_models_title"])
            assertEquals(case.path, case.expectedBody, strings["onboarding_recommended_models_body"])
            assertEquals(case.path, case.expectedDownload, strings["onboarding_recommended_models_download"])
            assertTrue(case.path, strings["onboarding_recommended_models_ocr_desc"].orEmpty().isNotBlank())
            assertTrue(
                case.path,
                strings["onboarding_recommended_models_translation_desc"].orEmpty().isNotBlank(),
            )
        }
    }

    @Test
    fun recommendedOcrAndHyMt3_shareOnePageAndOneDownloadAction() {
        val screenSource = sourceFile(
            "src/main/java/com/gameocr/app/onboarding/OnboardingScreen.kt"
        ).readText()
        val viewModelSource = sourceFile(
            "src/main/java/com/gameocr/app/onboarding/OnboardingViewModel.kt"
        ).readText()
        val markers = listOf(
            "OnboardingStep.RECOMMENDED_MODELS_DOWNLOAD",
            "private fun RecommendedModelsDownloadPage(",
            "R.string.onboarding_recommended_models_download",
            "onDownloadRecommendedModels = ::requestRecommendedModelsDownload",
            "viewModel.downloadMissingRecommendedModels(currentDraft, onWorkInfo =",
        )

        markers.forEach { marker ->
            assertTrue("$marker is missing", screenSource.contains(marker))
        }
        listOf(
            "OnboardingStep.PADDLE_OCR_DOWNLOAD",
            "OnboardingStep.HY_MT2_OFFLINE_DOWNLOAD",
            "private fun PaddleOcrDownloadPage(",
            "private fun HyMt2DownloadPage(",
        ).forEach { marker ->
            assertTrue("standalone download path must be removed: $marker", !screenSource.contains(marker))
        }
        assertTrue(
            "OCR and Hy-MT3 must be submitted through one download plan",
            viewModelSource.contains("recommendedModelsDownloadSpecs(") &&
                viewModelSource.contains("modelReadinessChecker::paddle") &&
                viewModelSource.contains(
                    "modelReadinessChecker.llm(OnboardingPolicy.mangaTranslationModel)"
                ) &&
                viewModelSource.contains("enqueueIndependentlyAndAwait(specs, onProgress, onWorkInfo = onWorkInfo)"),
        )
    }

    @Test
    fun japaneseMangaRecommendation_downloadsDetectorRecognizerAndOptionalSakura() {
        val screenSource = sourceFile(
            "src/main/java/com/gameocr/app/onboarding/OnboardingScreen.kt"
        ).readText()
        val viewModelSource = sourceFile(
            "src/main/java/com/gameocr/app/onboarding/OnboardingViewModel.kt"
        ).readText()
        assertTrue(
            "Japanese manga offline download must include Sakura",
            viewModelSource.contains(
                "modelReadinessChecker.llm(LlmModelKind.SAKURA_1_5B_Q4)"
            ),
        )
        assertTrue(
            "Manga model step must include the PP-OCRv6 Small detector",
            viewModelSource.contains(
                "modelReadinessChecker.paddle(PaddleModelVersion.V6_SMALL)"
            ),
        )
        assertTrue(
            "Manga model step must include the Manga OCR recognizer",
            viewModelSource.contains("modelReadinessChecker.mangaOcr()"),
        )
        val mangaPage = screenSource
            .substringAfter("private fun MangaOfflineDownloadPage(")
            .substringBefore("private fun CloudConfigPage(")
        assertTrue(
            "The Manga page must expose only OCR and optional translation readiness",
            listOf(
                "ready = readiness.ocrReady",
                "ready = readiness.sakuraReady",
            ).all(mangaPage::contains),
        )
        assertTrue(
            "The internal Paddle dependency must not have its own visible row",
            !mangaPage.contains("readiness.paddleReady") &&
                !mangaPage.contains("onboarding_manga_offline_paddle"),
        )
    }

    @Test
    fun unsupportedLocalLlm_usesMlKitFallbackAcrossPlanningAndSave() {
        val screenSource = sourceFile(
            "src/main/java/com/gameocr/app/onboarding/OnboardingScreen.kt"
        ).readText()
        val viewModelSource = sourceFile(
            "src/main/java/com/gameocr/app/onboarding/OnboardingViewModel.kt"
        ).readText()
        val policySource = sourceFile(
            "src/main/java/com/gameocr/app/onboarding/OnboardingModels.kt"
        ).readText()

        listOf(
            "OnboardingPolicy.stepsFor(currentDraft, localLlmSupported, cloudMangaOcrReady)",
            "includeSakura = localLlmSupported &&",
            "OnboardingPolicy.canUseOfflineTranslation(draft, localLlmSupported)",
            "SummaryPage(draft, localLlmSupported)",
        ).forEach { marker ->
            assertTrue("onboarding capability wiring is missing: $marker", screenSource.contains(marker))
        }
        assertTrue(
            "saved settings must use the same local-LLM capability",
            viewModelSource.contains(
                "localLlmSupported = modelReadinessChecker.isLocalLlmSupported()"
            ),
        )
        assertTrue(
            "unsupported local LLM must resolve to ML Kit",
            policySource.contains(
                "draft.usage != OnboardingUsage.MANGA || !localLlmSupported"
            ) && policySource.contains("TranslatorEngine.GOOGLE_ML_KIT"),
        )
    }

    private fun stringResources(file: File): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        return document.getElementsByTagName("string").let { nodes ->
            buildMap {
                repeat(nodes.length) { index ->
                    val node = nodes.item(index)
                    put(node.attributes.getNamedItem("name").nodeValue, node.textContent)
                }
            }
        }
    }

    private fun sourceFile(path: String): File =
        listOf(File(path), File("app", path)).firstOrNull { it.isFile }
            ?: error("Source file not found: $path")
}
