package com.example.ime

import java.util.Locale

/**
 * Định dạng văn bản nhận diện giọng nói tự động cho tiếng Việt và tiếng Anh:
 * - Chuyển các lệnh dấu câu đọc bằng lời ("phẩy", "chấm", "chấm hỏi", "chấm than", "xuống dòng"...)
 * - Tự động ngắt vế câu bằng dấu phẩy / dấu chấm ở các từ nối tự nhiên để tránh viết liền một đoạn dài
 * - Tự động nhận diện câu hỏi để đặt dấu "?" thay vì "."
 * - Tự động viết hoa đầu câu và sau các dấu kết thúc câu (".", "?", "!", xuống dòng)
 */
object VoiceTextFormatter {

    private val viSpokenReplacements = listOf(
        Regex("""\s*\b(dấu chấm hỏi|chấm hỏi|dấu hỏi)\b\s*""", RegexOption.IGNORE_CASE) to "? ",
        Regex("""\s*\b(dấu chấm than|chấm than|dấu cảm)\b\s*""", RegexOption.IGNORE_CASE) to "! ",
        Regex("""\s*\b(xuống dòng mới|xuống dòng|xuống hàng)\b\s*""", RegexOption.IGNORE_CASE) to "\n",
        Regex("""\s*\b(dấu chấm phẩy|chấm phẩy)\b\s*""", RegexOption.IGNORE_CASE) to "; ",
        Regex("""\s*\b(dấu hai chấm|hai chấm)\b\s*""", RegexOption.IGNORE_CASE) to ": ",
        Regex("""\s*\b(dấu chấm|chấm)\b\s*""", RegexOption.IGNORE_CASE) to ". ",
        Regex("""\s*\b(dấu phẩy|phẩy)\b\s*""", RegexOption.IGNORE_CASE) to ", ",
    )

    private val enSpokenReplacements = listOf(
        Regex("""\s*\b(question mark)\b\s*""", RegexOption.IGNORE_CASE) to "? ",
        Regex("""\s*\b(exclamation mark|exclamation point)\b\s*""", RegexOption.IGNORE_CASE) to "! ",
        Regex("""\s*\b(new line|next line)\b\s*""", RegexOption.IGNORE_CASE) to "\n",
        Regex("""\s*\b(semicolon)\b\s*""", RegexOption.IGNORE_CASE) to "; ",
        Regex("""\s*\b(colon)\b\s*""", RegexOption.IGNORE_CASE) to ": ",
        Regex("""\s*\b(period|full stop)\b\s*""", RegexOption.IGNORE_CASE) to ". ",
        Regex("""\s*\b(comma)\b\s*""", RegexOption.IGNORE_CASE) to ", ",
    )

    private val viIntroPhrases = listOf(
        "xin chào", "chào bạn", "chào anh", "chào chị", "chào em", "chào mọi người", "alo",
        "cảm ơn", "tuy nhiên", "ngoài ra", "hơn nữa", "bên cạnh đó", "vì vậy", "do đó",
        "cho nên", "tóm lại", "nói chung", "trước hết", "đầu tiên", "thứ nhất", "thứ hai",
        "thứ ba", "cuối cùng", "mặt khác", "thật ra", "thực ra", "tất nhiên", "dạ", "vâng",
        "nhân tiện", "ví dụ", "sau đó",
    )

    private val enIntroPhrases = listOf(
        "however", "therefore", "moreover", "furthermore", "meanwhile", "actually",
        "finally", "first", "second", "third", "also", "in addition", "for example",
        "on the other hand", "hello", "hi", "hey", "thanks", "thank you", "well",
        "yes", "no", "please", "sorry", "excuse me", "overall", "basically",
    )

    private val viSentenceStarters = listOf(
        "tuy nhiên", "ngoài ra", "hơn nữa", "bên cạnh đó", "vì vậy", "do đó",
        "tóm lại", "mặt khác", "cuối cùng", "tiếp theo", "một lúc sau", "sau cùng",
    )

    private val enSentenceStarters = listOf(
        "however", "therefore", "moreover", "furthermore", "meanwhile",
        "finally", "in addition", "on the other hand", "as a result",
    )

    private val viClauseConjunctions = listOf(
        "nhưng mà", "nhưng", "tuy nhiên", "bởi vì", "cho nên", "vì vậy", "do đó",
        "mặc dù", "trong khi", "sau đó", "trước khi", "hoặc là", "tức là",
    )

    private val enClauseConjunctions = listOf(
        "however", "therefore", "because", "although", "whereas", "otherwise",
        "but", "unless", "while", "since",
    )

    private val viQuestionSuffixes = listOf(
        "không", "chưa", "nhỉ", "chăng", "hả", "sao", "gì", "đâu", "nào", "mấy",
        "bao nhiêu", "khi nào", "lúc nào", "ở đâu", "tại sao", "vì sao", "thế nào", "như thế nào",
        "được không", "phải không", "đúng không", "có không", "chưa ạ", "không ạ", "vậy ạ",
    )

    private val viQuestionPhrases = listOf(
        "có phải", "tại sao", "vì sao", "bao nhiêu", "khi nào", "ở đâu", "làm sao",
        "thế nào", "như thế nào", "có thể nào", "mấy giờ",
    )

    private val enQuestionStarts = setOf(
        "what", "where", "when", "why", "who", "whom", "whose", "which", "how",
        "is", "are", "was", "were", "do", "does", "did", "can", "could",
        "would", "will", "should", "have", "has", "had",
    )

    /**
     * Định dạng một đoạn văn bản vừa nghe được.
     * @param raw Chuỗi thô từ SpeechRecognizer.
     * @param language Ngôn ngữ hiện tại (VI / EN).
     * @param precedingText Văn bản đứng ngay trước vị trí chèn (để biết có cần viết hoa đầu đoạn & thêm dấu cách).
     * @param finalize true nếu câu/đoạn đã kết thúc (thêm dấu chấm/hỏi cuối câu nếu còn thiếu).
     */
    fun format(
        raw: String,
        language: KeyboardLanguage,
        precedingText: String,
        finalize: Boolean,
    ): String {
        val cleanedInput = raw.trim().replace(Regex("""[ \t]+"""), " ")
        if (cleanedInput.isEmpty()) return ""

        val locale = if (language == KeyboardLanguage.VIETNAMESE) {
            Locale.forLanguageTag("vi-VN")
        } else {
            Locale.US
        }

        // 1. Replace spoken punctuation commands
        var text = cleanedInput
        val spokenRules = if (language == KeyboardLanguage.VIETNAMESE) {
            viSpokenReplacements
        } else {
            enSpokenReplacements
        }
        for ((pattern, replacement) in spokenRules) {
            text = pattern.replace(text, replacement)
        }

        // 2. Smart sentence splits & clause commas for unpunctuated spans
        val hasSignificantManualPunct = text.contains('.') || text.contains('?') || text.contains('!') || text.contains(',')
        if (!hasSignificantManualPunct || countWords(text) >= 9) {
            text = insertSmartPunctuation(text, language)
        }

        // 3. Normalize spacing around punctuation
        text = normalizePunctuationSpacing(text)

        // 4. Add terminal punctuation if finalizing
        val shouldStartCapital = isStartOfSentence(precedingText)
        if (finalize) {
            text = ensureTerminalPunctuation(text, language)
        }

        // 5. Capitalize sentence starts (+ "I" in English)
        text = capitalizeSentences(text, shouldStartCapital, language, locale)

        // 6. Add leading space if needed when appending after non-whitespace
        val needsLeadingSpace = precedingText.isNotEmpty() &&
            !precedingText.last().isWhitespace() &&
            !text.first().isWhitespace() &&
            text.first() !in charArrayOf('.', ',', '?', '!', ';', ':')
        return if (needsLeadingSpace) " $text" else text
    }

    /**
     * Đảm bảo đoạn văn bản trước con trỏ kết thúc bằng dấu câu hợp lý khi người dùng bấm tắt micro.
     */
    fun ensureEndingPunctuation(text: String, language: KeyboardLanguage): String {
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return ""
        val last = trimmed.last()
        if (last in charArrayOf('.', '?', '!', ':', ';', '\n')) return ""
        return if (isQuestionClause(lastSentenceOf(trimmed), language)) "?" else "."
    }

    private fun insertSmartPunctuation(input: String, language: KeyboardLanguage): String {
        val lines = input.split('\n')
        return lines.joinToString("\n") { line ->
            punctuateLine(line, language)
        }
    }

    private fun punctuateLine(line: String, language: KeyboardLanguage): String {
        var result = line.trim()
        if (result.isEmpty()) return ""

        val introPhrases = if (language == KeyboardLanguage.VIETNAMESE) viIntroPhrases else enIntroPhrases
        val sentenceStarters = if (language == KeyboardLanguage.VIETNAMESE) viSentenceStarters else enSentenceStarters
        val conjunctions = if (language == KeyboardLanguage.VIETNAMESE) viClauseConjunctions else enClauseConjunctions

        // Split long run-on speech at strong transition starters when preceded by at least 5 words
        for (starter in sentenceStarters) {
            val regex = Regex("""\s+(${Regex.escape(starter)})\b""", RegexOption.IGNORE_CASE)
            val sb = StringBuilder()
            var lastIdx = 0
            for (match in regex.findAll(result)) {
                val before = result.substring(0, match.range.first)
                val clauseBefore = lastClauseOf(before)
                val lastBefore = before.trimEnd().lastOrNull()
                val hasPunctBefore = lastBefore != null && lastBefore in charArrayOf('.', '?', '!', '\n', ';', ',')
                if (!hasPunctBefore && countWords(clauseBefore) >= 5) {
                    val punct = if (isQuestionClause(clauseBefore, language)) "?" else "."
                    sb.append(result, lastIdx, match.range.first)
                    sb.append(punct).append(' ').append(match.groupValues[1])
                    lastIdx = match.range.last + 1
                }
            }
            if (lastIdx > 0) {
                sb.append(result.substring(lastIdx))
                result = sb.toString()
            }
        }

        // Add comma after introductory phrase at start of a sentence (if followed by >= 2 words)
        val sentenceParts = splitKeepingDelimiters(result)
        val processedParts = sentenceParts.map { segment ->
            val trimmedSeg = segment.trimStart()
            if (trimmedSeg.isEmpty() || trimmedSeg[0] in charArrayOf('.', '?', '!', ';', ':')) {
                segment
            } else {
                var seg = trimmedSeg
                val leadingWs = segment.take(segment.length - trimmedSeg.length)
                for (intro in introPhrases) {
                    val introRegex = Regex("""^(${Regex.escape(intro)})\s+(.+)$""", RegexOption.IGNORE_CASE)
                    val m = introRegex.find(seg)
                    if (m != null) {
                        val phrase = m.groupValues[1]
                        val rest = m.groupValues[2]
                        if (!phrase.endsWith(",") && countWords(rest) >= 2 && !rest.startsWith(",")) {
                            seg = "$phrase, $rest"
                            break
                        }
                    }
                }
                // Insert comma before natural clause conjunctions if clause before has >= 4 words
                for (conj in conjunctions) {
                    val conjRegex = Regex("""\s+(${Regex.escape(conj)})\b""", RegexOption.IGNORE_CASE)
                    val sb = StringBuilder()
                    var lastIdx = 0
                    for (match in conjRegex.findAll(seg)) {
                        val before = seg.substring(0, match.range.first)
                        val beforeTrim = before.trimEnd()
                        val lastBefore = beforeTrim.lastOrNull()
                        val alreadyPunct = lastBefore != null && lastBefore in charArrayOf(',', '.', '?', '!', ';', ':')
                        val clauseWords = countWords(lastClauseOf(beforeTrim))
                        if (!alreadyPunct && clauseWords >= 4) {
                            // Avoid inserting comma right before a very short ending unless clear contrast
                            val after = seg.substring(match.range.last + 1).trimStart()
                            if (countWords(after) >= 2) {
                                sb.append(seg, lastIdx, match.range.first)
                                sb.append(", ").append(match.groupValues[1])
                                lastIdx = match.range.last + 1
                            }
                        }
                    }
                    if (lastIdx > 0) {
                        sb.append(seg.substring(lastIdx))
                        seg = sb.toString()
                    }
                }
                leadingWs + seg
            }
        }
        return processedParts.joinToString("")
    }

    private fun ensureTerminalPunctuation(text: String, language: KeyboardLanguage): String {
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return ""
        val lastChar = trimmed.last()
        if (lastChar in charArrayOf('.', '?', '!', ':', ';', '\n')) {
            return trimmed
        }
        if (lastChar == ',') {
            val base = trimmed.dropLast(1).trimEnd()
            if (base.isEmpty()) return ""
            return base + if (isQuestionClause(lastSentenceOf(base), language)) "?" else "."
        }
        val sentence = lastSentenceOf(trimmed)
        val punct = if (isQuestionClause(sentence, language)) "?" else "."
        return trimmed + punct
    }

    private fun isQuestionClause(clause: String, language: KeyboardLanguage): Boolean {
        val normalized = clause.trim().lowercase(
            if (language == KeyboardLanguage.VIETNAMESE) Locale.forLanguageTag("vi-VN") else Locale.US,
        ).trimEnd(',', '.', '!', ';', ':').trim()
        if (normalized.isEmpty()) return false
        val words = normalized.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.size < 2) return false

        return if (language == KeyboardLanguage.VIETNAMESE) {
            viQuestionPhrases.any { normalized.contains(it) } ||
                viQuestionSuffixes.any { suffix ->
                    normalized == suffix || normalized.endsWith(" $suffix")
                }
        } else {
            val first = words.first()
            enQuestionStarts.contains(first)
        }
    }

    private fun capitalizeSentences(
        text: String,
        startCapital: Boolean,
        language: KeyboardLanguage,
        locale: Locale,
    ): String {
        val sb = StringBuilder(text.length)
        var capitalizeNext = startCapital
        for (i in text.indices) {
            val ch = text[i]
            if (capitalizeNext && ch.isLetter()) {
                sb.append(ch.toString().uppercase(locale))
                capitalizeNext = false
            } else {
                sb.append(ch)
                if (ch == '.' || ch == '?' || ch == '!' || ch == '\n') {
                    capitalizeNext = true
                }
            }
        }

        var result = sb.toString()
        if (language == KeyboardLanguage.ENGLISH) {
            result = Regex("""\bi\b""").replace(result, "I")
            result = Regex("""\bi'(m|ve|ll|d)\b""", RegexOption.IGNORE_CASE).replace(result) { match ->
                "I'${match.groupValues[1].lowercase(Locale.US)}"
            }
        }
        return result
    }

    private fun normalizePunctuationSpacing(text: String): String {
        var result = text
        result = result.replace(Regex("""[ \t]+([,.;:?!])"""), "$1")
        result = result.replace(Regex("""([,.;:?!])([^\s,.;:?!\n])"""), "$1 $2")
        result = result.replace(Regex("""([.?!,])\1+"""), "$1")
        result = result.replace(Regex("""[ \t]{2,}"""), " ")
        result = result.replace(Regex("""[ \t]*\n[ \t]*"""), "\n")
        return result.trimStart(' ', '\t')
    }

    private fun splitKeepingDelimiters(text: String): List<String> {
        val parts = mutableListOf<String>()
        val sb = StringBuilder()
        for (ch in text) {
            if (ch == '.' || ch == '?' || ch == '!') {
                if (sb.isNotEmpty()) {
                    parts.add(sb.toString())
                    sb.clear()
                }
                parts.add(ch.toString())
            } else {
                sb.append(ch)
            }
        }
        if (sb.isNotEmpty()) parts.add(sb.toString())
        return parts
    }

    private fun lastSentenceOf(text: String): String {
        val idx = text.lastIndexOfAny(charArrayOf('.', '?', '!', '\n'))
        return if (idx >= 0) text.substring(idx + 1).trim() else text.trim()
    }

    private fun lastClauseOf(text: String): String {
        val idx = text.lastIndexOfAny(charArrayOf(',', '.', '?', '!', ';', ':', '\n'))
        return if (idx >= 0) text.substring(idx + 1).trim() else text.trim()
    }

    private fun countWords(text: String): Int {
        val t = text.trim()
        if (t.isEmpty()) return 0
        return t.split(Regex("""\s+""")).size
    }

    private fun isStartOfSentence(precedingText: String): Boolean {
        if (precedingText.isEmpty()) return true
        val trimmed = precedingText.trimEnd()
        if (trimmed.isEmpty()) return true
        val last = trimmed.last()
        return last == '.' || last == '!' || last == '?' || last == '\n'
    }
}
