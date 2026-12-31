package com.gameocr.app.textprocessing

import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

enum class ReplacementIssueKind {
    EMPTY_FIND,
    INVALID_REGEX,
    MISSING_GROUP,
    INVALID_REPLACEMENT,
}

/**
 * A rule that cannot be saved. [detail] is the regex engine message for [INVALID_REGEX], the
 * offending reference (`$3`, `${name}`) for [MISSING_GROUP], or the malformed fragment for
 * [INVALID_REPLACEMENT].
 */
data class ReplacementIssue(
    val ruleIndex: Int,
    val ruleId: String,
    val kind: ReplacementIssueKind,
    val detail: String = "",
)

/**
 * Compiles and runs string-replacement rules. The editor preview and the translation pipeline
 * both run the output of [compile] through [apply], so the preview shows exactly what
 * translation does.
 *
 * Replacement templates are expanded here instead of through Matcher.appendReplacement so that
 * validation, desktop tests and Android (whose regex is ICU-backed) share one set of semantics.
 */
object StringReplacementEngine {
    fun validate(rules: List<ReplacementRule>): List<ReplacementIssue> =
        rules.mapIndexedNotNull { index, rule -> compileRule(rule).issue(index, rule.id) }

    /** Invalid rules are skipped so one bad rule never blocks the others at translation time. */
    fun compile(rules: List<ReplacementRule>): List<CompiledRule> =
        rules.mapNotNull { rule -> (compileRule(rule) as? RuleCompilation.Ok)?.rule }

    /** Runs [rules] in order; each rule receives the previous rule's output. */
    fun apply(text: String, rules: List<CompiledRule>): String =
        rules.fold(text) { current, rule -> rule.apply(current) }

    private fun compileRule(rule: ReplacementRule): RuleCompilation {
        if (rule.find.isEmpty()) return RuleCompilation.Failed(ReplacementIssueKind.EMPTY_FIND)
        if (!rule.regex) {
            if (rule.exactMatch) {
                return RuleCompilation.Ok(
                    CompiledRule.PlainExact(rule.find, rule.replacement, rule.caseSensitive)
                )
            }
            val pattern = Pattern.compile(rule.find, Pattern.LITERAL or caseFlags(rule))
            return RuleCompilation.Ok(
                CompiledRule.PatternRule(pattern, listOf(TemplatePart.Literal(rule.replacement)), false)
            )
        }
        val pattern = try {
            Pattern.compile(rule.find, caseFlags(rule))
        } catch (error: PatternSyntaxException) {
            return RuleCompilation.Failed(
                ReplacementIssueKind.INVALID_REGEX,
                error.description ?: error.message.orEmpty(),
            )
        }
        val groupCount = pattern.matcher("").groupCount()
        return when (
            val template = ReplacementTemplate.parse(
                rule.replacement,
                groupCount,
                RegexGroupNames.extract(rule.find),
            )
        ) {
            is ReplacementTemplate.Parsed ->
                RuleCompilation.Ok(CompiledRule.PatternRule(pattern, template.parts, rule.exactMatch))
            is ReplacementTemplate.Invalid -> RuleCompilation.Failed(template.kind, template.detail)
        }
    }

    private fun caseFlags(rule: ReplacementRule): Int =
        if (rule.caseSensitive) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE

    private sealed interface RuleCompilation {
        fun issue(index: Int, id: String): ReplacementIssue?

        data class Ok(val rule: CompiledRule) : RuleCompilation {
            override fun issue(index: Int, id: String): ReplacementIssue? = null
        }

        data class Failed(val kind: ReplacementIssueKind, val detail: String = "") : RuleCompilation {
            override fun issue(index: Int, id: String) = ReplacementIssue(index, id, kind, detail)
        }
    }
}

sealed class CompiledRule {
    internal abstract fun apply(text: String): String

    internal class PlainExact(
        private val find: String,
        private val replacement: String,
        private val caseSensitive: Boolean,
    ) : CompiledRule() {
        override fun apply(text: String): String =
            if (text.equals(find, ignoreCase = !caseSensitive)) replacement else text
    }

    internal class PatternRule(
        private val pattern: Pattern,
        private val template: List<TemplatePart>,
        private val exactMatch: Boolean,
    ) : CompiledRule() {
        override fun apply(text: String): String {
            val matcher = pattern.matcher(text)
            if (exactMatch) {
                return if (matcher.matches()) StringBuilder().also { expand(it, matcher) }.toString() else text
            }
            var last = 0
            var builder: StringBuilder? = null
            while (matcher.find()) {
                val out = builder ?: StringBuilder(text.length).also { builder = it }
                out.append(text, last, matcher.start())
                expand(out, matcher)
                last = matcher.end()
            }
            val out = builder ?: return text
            out.append(text, last, text.length)
            return out.toString()
        }

        private fun expand(out: StringBuilder, matcher: Matcher) {
            for (part in template) {
                when (part) {
                    is TemplatePart.Literal -> out.append(part.text)
                    is TemplatePart.Group -> out.append(matcher.group(part.index).orEmpty())
                    is TemplatePart.Named -> out.append(matcher.group(part.name).orEmpty())
                }
            }
        }
    }
}

internal sealed interface TemplatePart {
    data class Literal(val text: String) : TemplatePart
    data class Group(val index: Int) : TemplatePart
    data class Named(val name: String) : TemplatePart
}

/** Parses java.util.regex replacement syntax: `$n`, `${name}`, and `\` escapes. */
internal object ReplacementTemplate {
    sealed interface Result
    data class Parsed(val parts: List<TemplatePart>) : Result
    data class Invalid(val kind: ReplacementIssueKind, val detail: String) : Result

    fun parse(replacement: String, groupCount: Int, groupNames: Set<String>): Result {
        val parts = mutableListOf<TemplatePart>()
        val literal = StringBuilder()
        fun flush() {
            if (literal.isNotEmpty()) {
                parts += TemplatePart.Literal(literal.toString())
                literal.setLength(0)
            }
        }
        var i = 0
        while (i < replacement.length) {
            when (val c = replacement[i]) {
                '\\' -> {
                    if (i + 1 >= replacement.length) {
                        return Invalid(ReplacementIssueKind.INVALID_REPLACEMENT, "\\")
                    }
                    literal.append(replacement[i + 1])
                    i += 2
                }
                '$' -> {
                    if (i + 1 >= replacement.length) {
                        return Invalid(ReplacementIssueKind.INVALID_REPLACEMENT, "$")
                    }
                    val next = replacement[i + 1]
                    if (next == '{') {
                        val close = replacement.indexOf('}', startIndex = i + 2)
                        if (close < 0) {
                            return Invalid(ReplacementIssueKind.INVALID_REPLACEMENT, replacement.substring(i))
                        }
                        val name = replacement.substring(i + 2, close)
                        if (!GROUP_NAME.matches(name)) {
                            return Invalid(
                                ReplacementIssueKind.INVALID_REPLACEMENT,
                                replacement.substring(i, close + 1),
                            )
                        }
                        if (name !in groupNames) {
                            return Invalid(ReplacementIssueKind.MISSING_GROUP, "\${$name}")
                        }
                        flush()
                        parts += TemplatePart.Named(name)
                        i = close + 1
                    } else if (next in '0'..'9') {
                        var reference = next - '0'
                        if (reference > groupCount) {
                            return Invalid(ReplacementIssueKind.MISSING_GROUP, "$$reference")
                        }
                        i += 2
                        // Like Matcher: keep consuming digits while the larger number is a real group.
                        while (i < replacement.length && replacement[i] in '0'..'9') {
                            val candidate = reference * 10 + (replacement[i] - '0')
                            if (candidate > groupCount) break
                            reference = candidate
                            i += 1
                        }
                        flush()
                        parts += TemplatePart.Group(reference)
                    } else {
                        return Invalid(ReplacementIssueKind.INVALID_REPLACEMENT, "$$next")
                    }
                }
                else -> {
                    literal.append(c)
                    i += 1
                }
            }
        }
        flush()
        return Parsed(parts)
    }

    private val GROUP_NAME = Regex("[A-Za-z][A-Za-z0-9]*")
}

/** Extracts `(?<name>...)` group names, ignoring escapes and character classes. */
internal object RegexGroupNames {
    fun extract(pattern: String): Set<String> {
        val names = linkedSetOf<String>()
        var i = 0
        var inClass = false
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' -> i += 2
                inClass -> {
                    if (c == ']') inClass = false
                    i += 1
                }
                c == '[' -> {
                    inClass = true
                    i += 1
                }
                c == '(' && pattern.startsWith("(?<", i) &&
                    i + 3 < pattern.length && pattern[i + 3].isLetter() -> {
                    val end = pattern.indexOf('>', i + 3)
                    if (end < 0) return names
                    names += pattern.substring(i + 3, end)
                    i = end + 1
                }
                else -> i += 1
            }
        }
        return names
    }
}
