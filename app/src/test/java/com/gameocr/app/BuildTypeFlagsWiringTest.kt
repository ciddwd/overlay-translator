package com.gameocr.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildTypeFlagsWiringTest {
    private val gradle = File("build.gradle.kts").readSourceText()

    private fun buildTypeBlock(name: String): String =
        Regex("""(?ms)^([ \t]*)$name\s*\{(.*?)^\1\}""")
            .find(gradle.substringAfter("buildTypes {"))?.groupValues?.get(2)
            ?: error("Missing build type $name")

    @Test
    fun buildTypes_tableDriven_keepDeveloperFeaturesOnlyInDebug() {
        data class Case(val buildType: String, val devBuild: String, val debuggableLine: String?)
        listOf(
            Case("debug", "true", "isDebuggable = false"),
            Case("release", "false", null),
        ).forEach { case ->
            val block = buildTypeBlock(case.buildType)
            assertTrue("${case.buildType} must declare DEV_BUILD=${case.devBuild}",
                block.contains("buildConfigField(\"boolean\", \"DEV_BUILD\", \"${case.devBuild}\")"))
            case.debuggableLine?.let { assertTrue("${case.buildType}: $it", block.contains(it)) }
            assertTrue("${case.buildType} must not be debuggable", !block.contains("isDebuggable = true"))
        }
    }

    @Test
    fun mainSources_neverGateOnBuildConfigDebug() {
        // BuildConfig.DEBUG follows isDebuggable, which is false in debug so baseline profiles apply.
        val offenders = File("src/main/java").walk()
            .filter { it.extension == "kt" || it.extension == "java" }
            .filter { it.readSourceText().contains("BuildConfig.DEBUG") }
            .map { it.path }
            .toList()
        assertEquals(emptyList<String>(), offenders)
    }
}
