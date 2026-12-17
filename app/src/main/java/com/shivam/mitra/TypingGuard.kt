package com.shivam.mitra

object TypingGuard {

    private val blockedSubstrings = listOf(
        "porn", "pornhub", "xvideos", "xnxx", "xhamster",
        "sexy", "chudai", "chuda", "chodna", "chudwane",
        "choot", "chut", "lund", "randi",
        "पोर्न", "सेक्स", "चुदाई", "चुदा",
        "चोदना", "चूत", "लंड", "रंडी"
    )

    private val exactShortWords = setOf(
        "sex", "xxx", "nude", "nudes", "boobs"
    )

    private val safeWords = setOf(
        "class", "assistant", "classic", "pass",
        "document", "button", "study", "student",
        "analytics", "channel", "college", "computer"
    )

    private val directBlockedPatterns = setOf<String>()

    private fun mapDevanagariChar(ch: Char): Char {
        return when (ch) {
            'ू' -> 'ु'
            'ी' -> 'ि'
            'ऊ' -> 'उ'
            'ई' -> 'इ'
            'ै', 'ॅ' -> 'े'
            'ौ', 'ॉ' -> 'ो'
            'ँ' -> 'ं'
            else -> ch
        }
    }

    fun normalizeForMatch(rawInput: String): String {
        if (rawInput.isBlank()) return ""

        val sb = StringBuilder()

        for (ch in rawInput.lowercase()) {
            when {
                ch in 'a'..'z' -> sb.append(ch)
                ch in '\u0900'..'\u097F' ->
                    sb.append(mapDevanagariChar(ch))
                ch.isWhitespace() -> sb.append(' ')
            }
        }

        val collapsed = StringBuilder()
        var previous: Char? = null
        var repeatCount = 0

        for (ch in sb) {
            if (ch == ' ') {
                if (collapsed.isNotEmpty() &&
                    collapsed.last() != ' ') {
                    collapsed.append(' ')
                }
                previous = null
                repeatCount = 0
                continue
            }

            if (ch == previous) {
                repeatCount++
                if (repeatCount < 2) {
                    collapsed.append(ch)
                }
            } else {
                collapsed.append(ch)
                previous = ch
                repeatCount = 0
            }
        }

        return collapsed.toString().trim()
    }

    fun shouldBlock(rawText: String?): Boolean {
        if (rawText.isNullOrBlank()) return false

        val lowerRaw = rawText.lowercase()
        val normalized = normalizeForMatch(rawText)

        if (normalized.isEmpty()) return false

        for (pattern in directBlockedPatterns) {
            if (pattern.isNotEmpty() &&
                lowerRaw.contains(pattern)) {
                return true
            }
        }

        val blockedRoots = blockedSubstrings.map {
            normalizeForMatch(it)
        }.filter { it.length >= 3 }

        val shortRoots = exactShortWords.map {
            normalizeForMatch(it)
        }

        val tokens = normalized.split(' ')
            .filter { it.isNotEmpty() }

        for (word in tokens) {
            if (word in safeWords) continue

            for (root in blockedRoots) {
                if (word.contains(root)) {
                    return true
                }
            }

            if (word in shortRoots) {
                return true
            }
        }

        val squashed = normalized.replace(" ", "")

        for (root in blockedRoots) {
            if (root.length >= 4 &&
                squashed.contains(root)) {
                return true
            }
        }

        for (root in shortRoots) {
            if (squashed == root ||
                squashed.endsWith(root)) {
                return true
            }
        }

        return false
    }

    fun containsBlockedContent(rawInput: String?): Boolean {
        return shouldBlock(rawInput)
    }
}
