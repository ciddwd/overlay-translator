package com.gameocr.app.textprocessing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringReplacementEngineTest {
    private data class Case(
        val name: String,
        val rules: List<ReplacementRule>,
        val input: String,
        val expected: String,
    )

    private fun rule(
        find: String,
        replacement: String = "",
        regex: Boolean = false,
        caseSensitive: Boolean = true,
        exactMatch: Boolean = false,
    ) = ReplacementRule(
        find = find,
        replacement = replacement,
        regex = regex,
        caseSensitive = caseSensitive,
        exactMatch = exactMatch,
    )

    /** The acceptance example, with the line break removed too (decision 4). */
    private val timestampLine = rule("(?m)^[ \\t]*\\d{1,2}:\\d{2}[ \\t]*$\\n?", regex = true)

    @Test
    fun apply_tableDriven_matchesDocumentedSemantics() {
        val cases = listOf(
            Case(
                "acceptance: whole-line timestamps removed with their line break, inline time kept",
                listOf(timestampLine),
                "12:30\n会议在 9:45 开始\n  7:05  \n记得带资料",
                "会议在 9:45 开始\n记得带资料",
            ),
            Case(
                "acceptance: timestamp as the last line leaves no trailing text",
                listOf(timestampLine),
                "记得带资料\n7:05",
                "记得带资料\n",
            ),
            Case(
                "acceptance: original regex without \\n? keeps the empty line",
                listOf(rule("(?m)^[ \\t]*\\d{1,2}:\\d{2}[ \\t]*$", regex = true)),
                "12:30\n正文",
                "\n正文",
            ),
            Case(
                "acceptance: post-translation plain replacement",
                listOf(rule("技能冷却", "冷却时间")),
                "技能冷却还剩 3 秒，等待技能冷却结束",
                "冷却时间还剩 3 秒，等待冷却时间结束",
            ),
            Case("plain text treats regex characters literally", listOf(rule("a.b", "X")), "a.b axb", "X axb"),
            Case("plain replacement inserts $ literally", listOf(rule("x", "$1\\")), "x", "$1\\"),
            Case("case-sensitive by default", listOf(rule("hp", "生命")), "HP hp", "HP 生命"),
            Case("case-insensitive", listOf(rule("hp", "生命", caseSensitive = false)), "HP hp Hp", "生命 生命 生命"),
            Case(
                "case-insensitive covers non-ASCII letters",
                listOf(rule("ÄRGER", "x", caseSensitive = false)),
                "ärger",
                "x",
            ),
            Case("empty replacement deletes", listOf(rule("【系统】")), "【系统】获得道具", "获得道具"),
            Case("exact plain replaces only the whole text", listOf(rule("OK", "好", exactMatch = true)), "OK!", "OK!"),
            Case("exact plain whole text", listOf(rule("OK", "好", exactMatch = true)), "OK", "好"),
            Case(
                "exact plain case-insensitive",
                listOf(rule("ok", "好", exactMatch = true, caseSensitive = false)),
                "OK",
                "好",
            ),
            Case(
                "regex capture groups",
                listOf(rule("(\\d+)秒", "$1 s", regex = true)),
                "还剩 30秒 和 5秒",
                "还剩 30 s 和 5 s",
            ),
            Case(
                "regex named group",
                listOf(rule("(?<name>[A-Z]+):", "【\${name}】", regex = true)),
                "ALICE: hi",
                "【ALICE】 hi",
            ),
            Case("escaped dollar in regex replacement", listOf(rule("(\\d+)", "\\$$1", regex = true)), "5", "$5"),
            Case(
                "multi-digit reference falls back like Matcher when the group does not exist",
                listOf(rule("(a)", "$12", regex = true)),
                "a",
                "a2",
            ),
            Case(
                "exact regex needs a full match",
                listOf(rule("\\d+", "N", regex = true, exactMatch = true)),
                "12a",
                "12a",
            ),
            Case("exact regex full match", listOf(rule("(\\d+)", "<$1>", regex = true, exactMatch = true)), "12", "<12>"),
            Case("(?s) lets dot cross lines", listOf(rule("(?s)<.*>", "", regex = true)), "a<b\nc>d", "ad"),
            Case("empty matches do not loop", listOf(rule("x*", "-", regex = true)), "ab", "-a-b-"),
            Case(
                "rules run in order: later rule sees earlier output",
                listOf(rule("A", "B"), rule("B", "C")),
                "A",
                "C",
            ),
            Case(
                "reversed order gives a different result",
                listOf(rule("B", "C"), rule("A", "B")),
                "A",
                "B",
            ),
            Case("no match returns the same text", listOf(rule("zzz", "y")), "abc", "abc"),
        )
        cases.forEach { case ->
            val compiled = StringReplacementEngine.compile(case.rules)
            assertEquals(case.name, case.rules.size, compiled.size)
            assertEquals(case.name, case.expected, StringReplacementEngine.apply(case.input, compiled))
        }
    }

    @Test
    fun validate_tableDriven_reportsIssuesOnTheRightRule() {
        data class V(val name: String, val rule: ReplacementRule, val kind: ReplacementIssueKind?, val detail: String? = null)
        val cases = listOf(
            V("empty find", rule(""), ReplacementIssueKind.EMPTY_FIND),
            V("empty find in regex mode", rule("", regex = true), ReplacementIssueKind.EMPTY_FIND),
            V("unclosed group", rule("(\\d+:\\d{2", regex = true), ReplacementIssueKind.INVALID_REGEX),
            V("dangling quantifier", rule("*a", regex = true), ReplacementIssueKind.INVALID_REGEX),
            V("missing numbered group", rule("(\\d+)秒", "$1（$2）", regex = true), ReplacementIssueKind.MISSING_GROUP, "$2"),
            V("group zero always exists", rule("\\d+", "[$0]", regex = true), null),
            V("missing named group", rule("(?<a>x)", "\${b}", regex = true), ReplacementIssueKind.MISSING_GROUP, "\${b}"),
            V("trailing backslash", rule("x", "a\\", regex = true), ReplacementIssueKind.INVALID_REPLACEMENT, "\\"),
            V("lone dollar", rule("x", "a$", regex = true), ReplacementIssueKind.INVALID_REPLACEMENT, "$"),
            V("dollar before a letter", rule("x", "\$a", regex = true), ReplacementIssueKind.INVALID_REPLACEMENT, "\$a"),
            V("unterminated named reference", rule("(?<a>x)", "\${a", regex = true), ReplacementIssueKind.INVALID_REPLACEMENT),
            V("plain mode never parses templates", rule("x", "$9\\"), null),
            V("plain mode accepts regex metacharacters", rule("(((", "x"), null),
            V("named group inside a character class is not a group", rule("[(?<a>)]", "\${a}", regex = true), ReplacementIssueKind.MISSING_GROUP),
            V("valid regex rule", rule("(?m)^\\s+$", "", regex = true), null),
        )
        cases.forEach { case ->
            val issues = StringReplacementEngine.validate(listOf(case.rule))
            if (case.kind == null) {
                assertTrue("${case.name}: $issues", issues.isEmpty())
            } else {
                assertEquals(case.name, 1, issues.size)
                assertEquals(case.name, case.kind, issues.single().kind)
                assertEquals(case.name, case.rule.id, issues.single().ruleId)
                case.detail?.let { assertEquals(case.name, it, issues.single().detail) }
            }
        }
    }

    @Test
    fun validate_multipleRules_reportsEachIndexAndCompileSkipsOnlyInvalidOnes() {
        val rules = listOf(
            rule("ok", "fine"),
            rule(""),
            rule("(", regex = true),
            rule("b", "c"),
        )
        val issues = StringReplacementEngine.validate(rules)
        assertEquals(listOf(1, 2), issues.map { it.ruleIndex })
        // At translation time the two valid rules still run, in order.
        val compiled = StringReplacementEngine.compile(rules)
        assertEquals(2, compiled.size)
        assertEquals("fine c", StringReplacementEngine.apply("ok b", compiled))
    }

    @Test
    fun regexGroupNames_tableDriven() {
        val cases = mapOf(
            "(?<a>x)(?<b2>y)" to setOf("a", "b2"),
            "(?<=x)(?<!y)" to emptySet(),
            "\\(?<a>x\\)" to emptySet(),
            "[(?<a>)](?<b>z)" to setOf("b"),
            "" to emptySet(),
        )
        cases.forEach { (pattern, expected) ->
            assertEquals(pattern, expected, RegexGroupNames.extract(pattern))
        }
    }
}
