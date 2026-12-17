package com.shivam.mitra

object TypingGuard {

    private val blockedSubstrings = listOf(
        "porn", "pornhub", "xvideos", "xnxx", "xhamster",
        "sexy", "chudai", "chuda", "chodna", "chudwane",
        "choot", "chut", "lund", "randi",
        "पोर्न", "सेक्स", "शेक्स", "चुदाई", "चुदा", "चोदना", "चूत", "लंड", "रंडी"
    )

    private val exactShortWords = setOf(
        "sex", "xxx", "nude", "nudes", "boobs"
    )

    fun containsBlockedContent(rawInput: String?): Boolean {
        if (rawInput.isNullOrBlank()) return false
        val lower = rawInput.lowercase()

        val tokens = lower.split(Regex("[^a-z0-9\\u0900-\\u097F]+"))
        for (token in tokens) {
            if (token in exactShortWords || token in blockedSubstrings) {
                return true
            }
        }

        val compact = lower.replace(Regex("[^a-z0-9\\u0900-\\u097F]"), "")
        for (word in blockedSubstrings) {
            if (compact.contains(word)) return true
        }
        for (shortWord in exactShortWords) {
            if (compact == shortWord || compact.endsWith(shortWord)) return true
        }
        return false
    }
}
