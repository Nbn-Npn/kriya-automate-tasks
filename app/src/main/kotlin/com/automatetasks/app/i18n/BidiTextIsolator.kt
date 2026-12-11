package com.automatetasks.app.i18n

/**
 * Pure Kotlin Unicode Bidirectional Algorithm isolate helper.
 * Wraps technical LTR tokens (Android package names, URLs, JSON/variable paths)
 * in U+2066 (LRI) ... U+2069 (PDI) so RTL Arabic and Hebrew sentences preserve
 * natural surrounding word order. Safe to run in both Android and JVM unit tests.
 */
object BidiTextIsolator {

    const val LRI: Char = '\u2066'
    const val PDI: Char = '\u2069'

    private val TECHNICAL_TOKEN_REGEX = Regex(
        pattern = """\u2066[^\u2066\u2069]*\u2069""" +
            """|\{\{[^}]+\}\}""" +
            """|https?://[^\s\u2066\u2069]+?(?=[.,;:!?)\]]*(?:\s|$|\u2066|\u2069))""" +
            """|[a-zA-Z_][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+|\[\d+\])+"""
    )

    fun isolateLtr(token: String): String {
        if (token.isEmpty()) return token
        if (token.length >= 2 && token.first() == LRI && token.last() == PDI) {
            return token
        }
        return "$LRI$token$PDI"
    }

    fun isolateTechnicalTokens(text: String): String {
        if (text.isEmpty()) return text
        return TECHNICAL_TOKEN_REGEX.replace(text) { match ->
            val value = match.value
            if (value.startsWith(LRI) && value.endsWith(PDI)) {
                value
            } else {
                "$LRI$value$PDI"
            }
        }
    }
}
