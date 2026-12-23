package com.emojipulse.app.emojipulse

object EmojiExtractor {
    private const val ZWJ = 0x200D
    private const val VARIATION_SELECTOR_16 = 0xFE0F
    private const val VARIATION_SELECTOR_15 = 0xFE0E
    private const val COMBINING_ENCLOSING_KEYCAP = 0x20E3

    // Matches WhatsApp / Telegram / Instagram reaction lines, e.g.:
    // `Sravanthi 😍 reacted ❤️ to "Paid ma"` or `You reacted with 😂`
    private val REACTION_PHRASE_REGEX = Regex(
        """\breacted(?:\s+with)?\s+(.{1,24})""",
        RegexOption.IGNORE_CASE
    )

    fun extractReactionEmoji(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val match = REACTION_PHRASE_REGEX.find(trimmed)
        if (match != null) {
            val afterReacted = match.groupValues[1]
            return extractUnique(afterReacted, maxCount = 1).firstOrNull()
        }

        val emojis = extractUnique(trimmed, maxCount = 2)
        if (emojis.size == 1) {
            val withoutDigits = trimmed.replace(Regex("""\d+"""), "").replace(Regex("""\s+"""), "")
            val normalizedEmoji = emojis.first()
            if (withoutDigits == normalizedEmoji ||
                trimmed.contains("reaction", ignoreCase = true)
            ) {
                return normalizedEmoji
            }
        }
        return null
    }

    fun isPureEmoji(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.length > 16) return false
        val emojis = extractUnique(trimmed, maxCount = 2)
        if (emojis.size != 1) return false
        val stripped = trimmed.replace(Regex("""\s+"""), "")
        return stripped == emojis.first()
    }

    fun extractUnique(input: String, maxCount: Int = 5): List<String> {
        if (input.isEmpty()) return emptyList()
        val results = LinkedHashSet<String>()
        var i = 0
        val length = input.length

        while (i < length && results.size < maxCount) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)

            // Regional indicator flag pair (e.g. 🇮🇳, 🇺🇸)
            if (isRegionalIndicator(cp)) {
                val nextIndex = i + charCount
                if (nextIndex < length) {
                    val nextCp = input.codePointAt(nextIndex)
                    if (isRegionalIndicator(nextCp)) {
                        val end = nextIndex + Character.charCount(nextCp)
                        results.add(input.substring(i, end))
                        i = end
                        continue
                    }
                }
            }

            // Keycap sequence (e.g. #️⃣, 1️⃣)
            if (isKeycapBase(cp)) {
                var end = i + charCount
                if (end < length && input.codePointAt(end) == VARIATION_SELECTOR_16) {
                    end += Character.charCount(VARIATION_SELECTOR_16)
                }
                if (end < length && input.codePointAt(end) == COMBINING_ENCLOSING_KEYCAP) {
                    end += Character.charCount(COMBINING_ENCLOSING_KEYCAP)
                    results.add(input.substring(i, end))
                    i = end
                    continue
                }
            }

            if (isEmojiBase(cp)) {
                val start = i
                var end = i + charCount
                var skipAsText = false

                while (end < length) {
                    val nextCp = input.codePointAt(end)
                    val nextCount = Character.charCount(nextCp)

                    when {
                        nextCp == VARIATION_SELECTOR_15 -> {
                            // Explicitly requested text presentation (e.g. ︎)
                            skipAsText = true
                            end += nextCount
                            break
                        }
                        nextCp == VARIATION_SELECTOR_16 || isSkinToneModifier(nextCp) -> {
                            end += nextCount
                        }
                        nextCp == ZWJ -> {
                            val afterZwj = end + nextCount
                            if (afterZwj < length) {
                                val joinedCp = input.codePointAt(afterZwj)
                                end = afterZwj + Character.charCount(joinedCp)
                            } else {
                                break
                            }
                        }
                        else -> break
                    }
                }

                if (!skipAsText) {
                    results.add(input.substring(start, end))
                }
                i = end
            } else {
                i += charCount
            }
        }

        return results.toList()
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isSkinToneModifier(cp: Int): Boolean = cp in 0x1F3FB..0x1F3FF

    private fun isKeycapBase(cp: Int): Boolean =
        cp == '#'.code || cp == '*'.code || cp in '0'.code..'9'.code

    private fun isEmojiBase(cp: Int): Boolean {
        return cp in 0x1F000..0x1FAFF || // All emoji blocks (Emoticons, Pictographs, Transport, Flags, Supplemental, Ext-A)
            cp in 0x2600..0x27BF ||      // Misc symbols & Dingbats (hearts, sparkles, checkmarks, etc.)
            cp in 0x2300..0x23FF ||      // Misc technical (watch, hourglass, media controls, etc.)
            cp in 0x2B00..0x2BFF ||      // Arrows, stars, circles, squares
            cp in 0x2194..0x21AA ||      // Emoji arrows
            cp in 0x25AA..0x25FE ||      // Geometric emoji blocks
            cp in 0x2934..0x2935 ||      // Curved arrows
            cp == 0x203C ||              // Double exclamation
            cp == 0x2049 ||              // Exclamation question
            cp == 0x2122 ||              // Trade mark
            cp == 0x2139 ||              // Information
            cp == 0x24C2 ||              // Circled M
            cp == 0x3030 ||              // Wavy dash
            cp == 0x303D ||
            cp == 0x3297 ||
            cp == 0x3299 ||
            cp == 0x2764 ||              // Red heart
            cp == 0x2763                 // Heart exclamation
    }
}
