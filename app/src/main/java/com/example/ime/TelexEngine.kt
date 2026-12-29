package com.example.ime

/**
 * Bộ xử lý gõ tiếng Việt kiểu Telex hoàn chỉnh:
 * - w đứng một mình (hoặc sau phụ âm) → ư, ww → w (giữ hoa/thường: W → Ư, WW → W)
 * - aw → ă, ow → ơ, uw → ư, uow / uwo → ươ
 * - aa → â, ee → ê, oo → ô, dd → đ
 * - Dấu thanh: s (sắc), f (huyền), r (hỏi), x (ngã), j (nặng), z (xóa dấu)
 * - Lặp lại phím biến đổi/dấu để hoàn nguyên ký tự gốc (aaa → aa, ddd → dd, ass → as, uww → uw)
 * - Bảo toàn chính xác chữ hoa/thường theo vị trí người dùng gõ
 */
object TelexEngine {

    enum class Tone(val index: Int) {
        NONE(0),
        SAC(1),   // s
        HUYEN(2), // f
        HOI(3),   // r
        NGA(4),   // x
        NANG(5),  // j
    }

    enum class BaseVowel(val chars: String) {
        A("aáàảãạ"),
        AW("ăắằẳẵặ"),
        AA("âấầẩẫậ"),
        E("eéèẻẽẹ"),
        EE("êếềểễệ"),
        I("iíìỉĩị"),
        O("oóòỏõọ"),
        OO("ôốồổỗộ"),
        OW("ơớờởỡợ"),
        U("uúùủũụ"),
        UW("ưứừửữự"),
        Y("yýỳỷỹỵ"),
    }

    private data class VowelInfo(val base: BaseVowel, val tone: Tone, val isUpper: Boolean)

    private val vowelLookup: Map<Char, VowelInfo> = buildMap {
        for (base in BaseVowel.entries) {
            base.chars.forEachIndexed { idx, ch ->
                val tone = Tone.entries[idx]
                put(ch, VowelInfo(base, tone, false))
                put(ch.uppercaseChar(), VowelInfo(base, tone, true))
            }
        }
    }

    private val toneKeys: Map<Char, Tone> = mapOf(
        's' to Tone.SAC,
        'f' to Tone.HUYEN,
        'r' to Tone.HOI,
        'x' to Tone.NGA,
        'j' to Tone.NANG,
    )

    private data class Cell(
        val ch: Char,
        val fromStandaloneW: Boolean = false,
        val escaped: Boolean = false,
    )

    /**
     * Xử lý gõ thêm một ký tự [inputChar] vào từ đang soạn thảo [word].
     * Trả về chuỗi từ mới sau khi áp dụng quy tắc Telex.
     */
    fun processKey(
        word: String,
        inputChar: Char,
        standaloneWToU: Boolean = true,
        escapedKeys: Set<String> = emptySet(),
    ): TelexStepResult {
        val lower = inputChar.lowercaseChar()

        if (word.isEmpty()) {
            return if (lower == 'w' && standaloneWToU && "w_standalone" !in escapedKeys) {
                val uHorn = if (inputChar.isUpperCase()) 'Ư' else 'ư'
                TelexStepResult(
                    newWord = uHorn.toString(),
                    transformed = true,
                    rawMeta = TelexMeta(
                        lastStandaloneW = true,
                        escapedKeys = escapedKeys + "last_standalone_w",
                    ),
                )
            } else {
                TelexStepResult(newWord = word + inputChar, transformed = false)
            }
        }

        // Only process ASCII letters as Telex modifiers
        if (lower !in 'a'..'z') {
            return TelexStepResult(newWord = word + inputChar, transformed = false)
        }

        val result = when (lower) {
            'w' -> handleW(word, inputChar, standaloneWToU, escapedKeys)
            'a' -> handleDoubleVowel(word, inputChar, BaseVowel.A, BaseVowel.AA, escapedKeys)
            'e' -> handleDoubleVowel(word, inputChar, BaseVowel.E, BaseVowel.EE, escapedKeys)
            'o' -> handleDoubleVowel(word, inputChar, BaseVowel.O, BaseVowel.OO, escapedKeys)
            'd' -> handleD(word, inputChar, escapedKeys)
            's', 'f', 'r', 'x', 'j' -> handleTone(word, inputChar, toneKeys.getValue(lower), escapedKeys)
            'z' -> handleRemoveTone(word, inputChar, escapedKeys)
            else -> null
        }

        return result ?: TelexStepResult(
            newWord = word + inputChar,
            transformed = false,
            rawMeta = TelexMeta(
                escapedKeys = escapedKeys - "last_standalone_w" - "last_uw",
            ),
        )
    }

    /**
     * Overload tiện ích chỉ nhận state đơn giản để dùng trong các bài test hoặc caller không cần meta.
     */
    fun applySequence(sequence: String, standaloneWToU: Boolean = true): String {
        var current = ""
        var meta = TelexMeta()
        for (ch in sequence) {
            if (!ch.isLetter()) {
                current += ch
                meta = TelexMeta()
                continue
            }
            val step = processKey(current, ch, standaloneWToU, meta.escapedKeys)
            current = step.newWord
            meta = step.rawMeta
        }
        return current
    }

    private fun handleW(
        word: String,
        inputChar: Char,
        standaloneWToU: Boolean,
        escapedKeys: Set<String>,
    ): TelexStepResult {
        val lastChar = word.last()
        val lastInfo = vowelLookup[lastChar]

        // 1) After standalone w was already reverted to literal w, keep appending w literally
        if ("w_standalone" in escapedKeys || "w_escaped" in escapedKeys || "uw_escaped" in escapedKeys) {
            return TelexStepResult(
                newWord = word + inputChar,
                transformed = false,
                rawMeta = TelexMeta(escapedKeys = escapedKeys),
            )
        }

        // 2) Revert immediate standalone ư (from w or consonant+w) back to literal w (ww -> w, tww -> tw)
        if ("last_standalone_w" in escapedKeys && lastInfo != null && lastInfo.base == BaseVowel.UW && lastInfo.tone == Tone.NONE) {
            val wChar = if (lastInfo.isUpper) 'W' else 'w'
            val flag = if (word.length == 1) "w_standalone" else "w_escaped"
            return TelexStepResult(
                newWord = word.dropLast(1) + wChar,
                transformed = true,
                rawMeta = TelexMeta(escapedKeys = (escapedKeys - "last_standalone_w") + flag),
            )
        }

        // 3) Revert immediate uw -> ư back to literal uw (uww -> uw)
        if ("last_uw" in escapedKeys && lastInfo != null && lastInfo.base == BaseVowel.UW && lastInfo.tone == Tone.NONE) {
            val uChar = if (lastInfo.isUpper) 'U' else 'u'
            return TelexStepResult(
                newWord = word.dropLast(1) + uChar + inputChar,
                transformed = true,
                rawMeta = TelexMeta(escapedKeys = (escapedKeys - "last_uw") + "uw_escaped"),
            )
        }

        // 4) Check existing vowel cluster for tone & diacritic modifications
        val cluster = findLastVowelCluster(word)

        // 3) If word has vowel cluster containing uo / uơ / ưo -> convert pair to ươ
        if (cluster != null) {
            val chars = word.toCharArray()
            val uoIndex = findUoPairIndex(chars, cluster)
            if (uoIndex != null) {
                val first = vowelLookup.getValue(chars[uoIndex])
                val second = vowelLookup.getValue(chars[uoIndex + 1])
                val activeTone = extractTone(chars, cluster)
                val alreadyUoHorn = first.base == BaseVowel.UW && second.base == BaseVowel.OW
                if (!alreadyUoHorn) {
                    chars[uoIndex] = makeVowel(BaseVowel.UW, Tone.NONE, first.isUpper)
                    chars[uoIndex + 1] = makeVowel(BaseVowel.OW, Tone.NONE, second.isUpper)
                    if (activeTone != Tone.NONE) {
                        clearTones(chars, cluster)
                        applyToneToCluster(chars, cluster, activeTone)
                    }
                    return TelexStepResult(
                        newWord = String(chars),
                        transformed = true,
                        rawMeta = TelexMeta(escapedKeys = escapedKeys + "last_uow"),
                    )
                } else if ("auto_uow" in escapedKeys) {
                    // User typed uwow (e.g. nguwowif, dduwowcj) -> absorb redundant w cleanly
                    return TelexStepResult(
                        newWord = word,
                        transformed = true,
                        rawMeta = TelexMeta(escapedKeys = (escapedKeys - "auto_uow") + "last_uow"),
                    )
                } else {
                    // Revert ươ -> uo + w
                    chars[uoIndex] = makeVowel(BaseVowel.U, Tone.NONE, first.isUpper)
                    chars[uoIndex + 1] = makeVowel(BaseVowel.O, Tone.NONE, second.isUpper)
                    if (activeTone != Tone.NONE) {
                        clearTones(chars, cluster)
                        applyToneToCluster(chars, cluster, activeTone)
                    }
                    return TelexStepResult(
                        newWord = String(chars) + inputChar,
                        transformed = true,
                        rawMeta = TelexMeta(escapedKeys = (escapedKeys - "last_uow") + "uw_escaped"),
                    )
                }
            }

            // 4) Modify a/ă, o/ơ, u/ư inside the vowel cluster (preferring the last applicable vowel)
            val targetIdx = findWTargetIndex(chars, cluster)
            if (targetIdx != null) {
                val info = vowelLookup.getValue(chars[targetIdx])
                val activeTone = extractTone(chars, cluster)
                val newBase = when (info.base) {
                    BaseVowel.A, BaseVowel.AA -> BaseVowel.AW
                    BaseVowel.O, BaseVowel.OO -> BaseVowel.OW
                    BaseVowel.U -> BaseVowel.UW
                    BaseVowel.AW -> null // revert
                    BaseVowel.OW -> null // revert
                    BaseVowel.UW -> null // revert
                    else -> null
                }
                if (newBase != null) {
                    chars[targetIdx] = makeVowel(newBase, info.tone, info.isUpper)
                    // Re-place tone in case modifying vowel changes priority (e.g., hoa -> hoă, hoặc)
                    if (activeTone != Tone.NONE) {
                        clearTones(chars, cluster)
                        applyToneToCluster(chars, cluster, activeTone)
                    }
                    val nextFlags = if (newBase == BaseVowel.UW) {
                        escapedKeys + "last_uw"
                    } else {
                        escapedKeys - "last_standalone_w" - "last_uw"
                    }
                    return TelexStepResult(
                        newWord = String(chars),
                        transformed = true,
                        rawMeta = TelexMeta(escapedKeys = nextFlags),
                    )
                } else if (info.base in listOf(BaseVowel.AW, BaseVowel.OW, BaseVowel.UW)) {
                    // Revert modified vowel back to plain vowel and append literal w
                    val revertedBase = when (info.base) {
                        BaseVowel.AW -> BaseVowel.A
                        BaseVowel.OW -> BaseVowel.O
                        BaseVowel.UW -> BaseVowel.U
                        else -> info.base
                    }
                    chars[targetIdx] = makeVowel(revertedBase, info.tone, info.isUpper)
                    if (activeTone != Tone.NONE) {
                        clearTones(chars, cluster)
                        applyToneToCluster(chars, cluster, activeTone)
                    }
                    return TelexStepResult(
                        newWord = String(chars) + inputChar,
                        transformed = true,
                        rawMeta = TelexMeta(escapedKeys = (escapedKeys - "last_uw") + "uw_escaped"),
                    )
                }
            }
        }

        // 5) Standalone w after consonants (no vowel yet in word, e.g., tw -> tư, ngw -> ngư)
        if (standaloneWToU && cluster == null) {
            val uHorn = if (inputChar.isUpperCase()) 'Ư' else 'ư'
            return TelexStepResult(
                newWord = word + uHorn,
                transformed = true,
                rawMeta = TelexMeta(
                    lastStandaloneW = true,
                    escapedKeys = escapedKeys + "last_standalone_w",
                ),
            )
        }

        return TelexStepResult(newWord = word + inputChar, transformed = false)
    }

    private fun handleDoubleVowel(
        word: String,
        inputChar: Char,
        plainBase: BaseVowel,
        circumflexBase: BaseVowel,
        escapedKeys: Set<String>,
    ): TelexStepResult? {
        val escapeKey = "escape_${plainBase.name}"
        if (escapeKey in escapedKeys) return null

        // Auto-upgrade 'o' typed right after 'ư' to 'ơ' (so 'nguwoif' -> 'người', 'dduwocj' -> 'được')
        if (plainBase == BaseVowel.O) {
            val prevInfo = vowelLookup[word.last()]
            if (prevInfo != null && prevInfo.base == BaseVowel.UW) {
                val oHorn = makeVowel(BaseVowel.OW, Tone.NONE, inputChar.isUpperCase())
                return TelexStepResult(
                    newWord = word + oHorn,
                    transformed = true,
                    rawMeta = TelexMeta(
                        escapedKeys = (escapedKeys - "last_standalone_w" - "last_uw") + "auto_uow",
                    ),
                )
            }
        }

        val cluster = findLastVowelCluster(word) ?: return null
        val chars = word.toCharArray()

        // Search inside cluster from right to left for matching plain or circumflex vowel
        var matchIndex = -1
        for (i in cluster.last downTo cluster.first) {
            val info = vowelLookup[chars[i]] ?: continue
            if (info.base == plainBase || info.base == circumflexBase) {
                matchIndex = i
                break
            }
        }
        if (matchIndex == -1) return null

        // Special guard: if we already have plain vowel AND user is typing a valid diphthong like
        // "oa" after "o" (different vowel), that doesn't enter here. Here inputChar == plainBase.
        // Avoid turning "gia" + "a" when not desired? Actually in Telex, "aa" -> "â", "ca" + "a" -> "câ",
        // "toa" + "a" -> "toâ" (wait: in Vietnamese "oaa" is rare, standard Telex allows it).
        val info = vowelLookup.getValue(chars[matchIndex])
        val activeTone = extractTone(chars, cluster)

        return if (info.base == plainBase) {
            chars[matchIndex] = makeVowel(circumflexBase, info.tone, info.isUpper)
            if (activeTone != Tone.NONE) {
                clearTones(chars, cluster)
                applyToneToCluster(chars, cluster, activeTone)
            }
            TelexStepResult(
                newWord = String(chars),
                transformed = true,
                rawMeta = TelexMeta(escapedKeys = escapedKeys - "last_standalone_w" - "last_uw"),
            )
        } else {
            // Double again -> revert circumflex and append literal key (aaa -> aa, eee -> ee, ooo -> oo)
            chars[matchIndex] = makeVowel(plainBase, info.tone, info.isUpper)
            if (activeTone != Tone.NONE) {
                clearTones(chars, cluster)
                applyToneToCluster(chars, cluster, activeTone)
            }
            TelexStepResult(
                newWord = String(chars) + inputChar,
                transformed = true,
                rawMeta = TelexMeta(escapedKeys = escapedKeys + escapeKey),
            )
        }
    }

    private fun handleD(
        word: String,
        inputChar: Char,
        escapedKeys: Set<String>,
    ): TelexStepResult? {
        if ("escape_D" in escapedKeys) return null
        val first = word.first()
        if (first == 'd' || first == 'D') {
            val strokeD = if (first.isUpperCase()) 'Đ' else 'đ'
            return TelexStepResult(
                newWord = strokeD + word.substring(1),
                transformed = true,
                rawMeta = TelexMeta(escapedKeys = escapedKeys - "last_standalone_w"),
            )
        }
        if (first == 'đ' || first == 'Đ') {
            // Only revert dd -> d + d when typed right at word start (ddd -> dd) or after another d
            if (word.length == 1 || word.last().lowercaseChar() == 'd' || word.last().lowercaseChar() == 'đ') {
                val plainD = if (first.isUpperCase()) 'D' else 'd'
                return TelexStepResult(
                    newWord = plainD + word.substring(1) + inputChar,
                    transformed = true,
                    rawMeta = TelexMeta(escapedKeys = escapedKeys + "escape_D"),
                )
            }
        }
        return null
    }

    private fun handleTone(
        word: String,
        inputChar: Char,
        tone: Tone,
        escapedKeys: Set<String>,
    ): TelexStepResult? {
        val cluster = findLastVowelCluster(word) ?: return null
        val chars = word.toCharArray()
        val currentTone = extractTone(chars, cluster)
        val cleanedMeta = TelexMeta(escapedKeys = escapedKeys - "last_standalone_w" - "last_uw")

        return if (currentTone == tone) {
            // Pressing the same tone key again removes the tone and appends the literal key (e.g. ass -> as)
            clearTones(chars, cluster)
            TelexStepResult(
                newWord = String(chars) + inputChar,
                transformed = true,
                rawMeta = cleanedMeta,
            )
        } else {
            clearTones(chars, cluster)
            applyToneToCluster(chars, cluster, tone)
            TelexStepResult(
                newWord = String(chars),
                transformed = true,
                rawMeta = cleanedMeta,
            )
        }
    }

    private fun handleRemoveTone(
        word: String,
        inputChar: Char,
        escapedKeys: Set<String>,
    ): TelexStepResult? {
        val cluster = findLastVowelCluster(word) ?: return null
        val chars = word.toCharArray()
        val currentTone = extractTone(chars, cluster)
        return if (currentTone != Tone.NONE) {
            clearTones(chars, cluster)
            TelexStepResult(
                newWord = String(chars),
                transformed = true,
                rawMeta = TelexMeta(escapedKeys = escapedKeys - "last_standalone_w" - "last_uw"),
            )
        } else {
            null
        }
    }

    private fun findLastVowelCluster(word: String): IntRange? {
        if (word.isEmpty()) return null
        // Find end of last contiguous vowel sequence
        var end = word.length - 1
        while (end >= 0 && word[end] !in vowelLookup) {
            end--
        }
        if (end < 0) return null

        var start = end
        while (start - 1 >= 0 && word[start - 1] in vowelLookup) {
            start--
        }

        // Skip initial 'q' + 'u' onset if followed by another vowel (e.g., "qua" -> vowel cluster is "a")
        if (start > 0 && word[start - 1].lowercaseChar() == 'q' &&
            word[start].lowercaseChar() == 'u' && end > start
        ) {
            start++
        }

        // Skip initial 'g' + 'i' onset if followed by another vowel (e.g., "gia" -> vowel cluster is "a")
        if (start == 1 && word[0].lowercaseChar() == 'g' &&
            (word[start].lowercaseChar() == 'i' || vowelLookup[word[start]]?.base == BaseVowel.I) &&
            end > start
        ) {
            start++
        }

        return if (start <= end) start..end else null
    }

    private fun findUoPairIndex(chars: CharArray, cluster: IntRange): Int? {
        for (i in cluster.first until cluster.last) {
            val a = vowelLookup[chars[i]] ?: continue
            val b = vowelLookup[chars[i + 1]] ?: continue
            val firstIsU = a.base == BaseVowel.U || a.base == BaseVowel.UW
            val secondIsO = b.base == BaseVowel.O || b.base == BaseVowel.OW
            if (firstIsU && secondIsO) return i
        }
        return null
    }

    private fun findWTargetIndex(chars: CharArray, cluster: IntRange): Int? {
        // Prefer rightmost plain a/o/u first
        for (i in cluster.last downTo cluster.first) {
            val info = vowelLookup[chars[i]] ?: continue
            if (info.base == BaseVowel.A || info.base == BaseVowel.O || info.base == BaseVowel.U) {
                return i
            }
        }
        // Otherwise allow circumflex aa/oo to shift to aw/ow, or already-modified to revert
        for (i in cluster.last downTo cluster.first) {
            val info = vowelLookup[chars[i]] ?: continue
            if (info.base in listOf(
                    BaseVowel.AA, BaseVowel.OO,
                    BaseVowel.AW, BaseVowel.OW, BaseVowel.UW,
                )
            ) {
                return i
            }
        }
        return null
    }

    private fun extractTone(chars: CharArray, cluster: IntRange): Tone {
        for (i in cluster) {
            val info = vowelLookup[chars[i]] ?: continue
            if (info.tone != Tone.NONE) return info.tone
        }
        return Tone.NONE
    }

    private fun clearTones(chars: CharArray, cluster: IntRange) {
        for (i in cluster) {
            val info = vowelLookup[chars[i]] ?: continue
            if (info.tone != Tone.NONE) {
                chars[i] = makeVowel(info.base, Tone.NONE, info.isUpper)
            }
        }
    }

    private fun applyToneToCluster(chars: CharArray, cluster: IntRange, tone: Tone) {
        val targetIndex = chooseToneTargetIndex(chars, cluster)
        val info = vowelLookup[chars[targetIndex]] ?: return
        chars[targetIndex] = makeVowel(info.base, tone, info.isUpper)
    }

    private fun chooseToneTargetIndex(chars: CharArray, cluster: IntRange): Int {
        val len = cluster.last - cluster.first + 1
        if (len == 1) return cluster.first

        // Priority 1: Special pair ươ -> always place tone on ơ
        for (i in cluster.first until cluster.last) {
            val a = vowelLookup[chars[i]] ?: continue
            val b = vowelLookup[chars[i + 1]] ?: continue
            if (a.base == BaseVowel.UW && b.base == BaseVowel.OW) {
                return i + 1
            }
        }

        // Priority 2: Any vowel with circumflex (â, ê, ô), breve (ă), or horn (ơ, ư)
        var modifiedIndex = -1
        for (i in cluster) {
            val info = vowelLookup[chars[i]] ?: continue
            if (info.base in listOf(
                    BaseVowel.AA, BaseVowel.EE, BaseVowel.OO,
                    BaseVowel.AW, BaseVowel.OW, BaseVowel.UW,
                )
            ) {
                modifiedIndex = i
            }
        }
        if (modifiedIndex != -1) return modifiedIndex

        val hasFinalConsonant = cluster.last < chars.lastIndex

        // Priority 3: 2 vowels
        if (len == 2) {
            return if (hasFinalConsonant) cluster.last else cluster.first
        }

        // Priority 4: 3+ vowels -> middle vowel
        return cluster.first + 1
    }

    private fun makeVowel(base: BaseVowel, tone: Tone, isUpper: Boolean): Char {
        val ch = base.chars[tone.index]
        return if (isUpper) ch.uppercaseChar() else ch
    }
}

data class TelexMeta(
    val lastStandaloneW: Boolean = false,
    val escapedKeys: Set<String> = emptySet(),
)

data class TelexStepResult(
    val newWord: String,
    val transformed: Boolean,
    val rawMeta: TelexMeta = TelexMeta(),
)
