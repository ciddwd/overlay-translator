package com.gameocr.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaselineProfileRulesTest {
    private val profile = File("src/main/baseline-prof.txt")
    private val rules: List<String> by lazy {
        profile.readSourceText().lines().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    @Test
    fun profileHasUniqueValidWildcardRules() {
        val wildcardMethodRule = Regex("""^H?S?P?L(com/gameocr/app/[a-z]+)/\*\*->\*\*\(\*\*\)\*\*$""")
        assertTrue("profile must contain rules", rules.isNotEmpty())
        rules.forEach { rule ->
            assertTrue("malformed rule: $rule", wildcardMethodRule.matches(rule))
        }
        assertEquals("duplicate rules", rules.size, rules.toSet().size)
    }

    @Test
    fun rulesTargetNonEmptyPackages() {
        rules.forEach { rule ->
            val pkg = rule.substringAfter('L').substringBefore("/**")
            val dir = File("src/main/java/$pkg")
            assertTrue("rule targets a missing package: $rule", dir.isDirectory)
            assertTrue("rule targets an empty package: $rule", dir.walk().any { it.extension == "kt" })
        }
    }
}
