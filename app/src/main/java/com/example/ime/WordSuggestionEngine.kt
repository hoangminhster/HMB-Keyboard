package com.example.ime

import java.text.Normalizer

/**
 * Bộ gợi ý từ ngoại tuyến siêu nhanh cho cả tiếng Việt và tiếng Anh:
 * - Khớp tiền tố chính xác (ưu tiên giữ dấu) và khớp không dấu cho tiếng Việt
 * - Gợi ý từ tiếp theo theo ngữ cảnh cơ bản khi vừa nhấn dấu cách
 * - Bảo toàn kiểu chữ hoa/thường theo từ đang gõ
 */
object WordSuggestionEngine {

    private data class DictEntry(
        val word: String,
        val normalized: String,
    )

    private val viEntries: List<DictEntry> by lazy {
        VIETNAMESE_WORDS.distinct().map { w -> DictEntry(w, normalizeDiacritics(w)) }
    }

    private val enEntries: List<DictEntry> by lazy {
        ENGLISH_WORDS.distinct().map { w -> DictEntry(w, w.lowercase()) }
    }

    fun getSuggestions(
        language: KeyboardLanguage,
        composingWord: String,
        previousWord: String,
        maxResults: Int = 3,
    ): List<String> {
        if (composingWord.isBlank()) {
            return predictNextWords(language, previousWord, maxResults)
        }

        val entries = when (language) {
            KeyboardLanguage.VIETNAMESE -> viEntries
            KeyboardLanguage.ENGLISH -> enEntries
        }

        val lowerQuery = composingWord.lowercase()
        val normQuery = normalizeDiacritics(composingWord)

        val exactMatches = mutableListOf<String>()
        val normalizedMatches = mutableListOf<String>()

        for (entry in entries) {
            val lowerWord = entry.word.lowercase()
            if (lowerWord == lowerQuery) {
                continue
            }
            when {
                lowerWord.startsWith(lowerQuery) -> exactMatches.add(entry.word)
                language == KeyboardLanguage.VIETNAMESE && entry.normalized.startsWith(normQuery) ->
                    normalizedMatches.add(entry.word)
            }
            if (exactMatches.size >= maxResults * 2 && normalizedMatches.size >= maxResults) {
                break
            }
        }

        val combined = (exactMatches + normalizedMatches)
            .distinctBy { it.lowercase() }
            .sortedWith(
                compareBy<String>(
                    { !it.lowercase().startsWith(lowerQuery) },
                    { it.length },
                ),
            )
            .take(maxResults)

        return combined.map { applyCaseTemplate(composingWord, it) }
    }

    private fun predictNextWords(
        language: KeyboardLanguage,
        previousWord: String,
        maxResults: Int,
    ): List<String> {
        val prevLower = previousWord.trim().lowercase()
        val map = when (language) {
            KeyboardLanguage.VIETNAMESE -> VI_NEXT_WORD
            KeyboardLanguage.ENGLISH -> EN_NEXT_WORD
        }
        val contextual = map[prevLower]
        if (!contextual.isNullOrEmpty()) {
            return contextual.take(maxResults)
        }
        return when (language) {
            KeyboardLanguage.VIETNAMESE -> listOf("tôi", "bạn", "có")
            KeyboardLanguage.ENGLISH -> listOf("I", "the", "you")
        }.take(maxResults)
    }

    private fun applyCaseTemplate(source: String, target: String): String {
        if (source.isEmpty() || target.isEmpty()) return target
        // Preserve canonical proper nouns like "Việt", "Nam", "Anh", "I"
        if (target[0].isUpperCase() && source.all { it.isLowerCase() }) {
            return target
        }
        return when {
            source.length > 1 && source.all { it.isUpperCase() } -> target.uppercase()
            source[0].isUpperCase() -> target.replaceFirstChar { it.uppercaseChar() }
            else -> target
        }
    }

    private fun normalizeDiacritics(input: String): String {
        val decomposed = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')
    }

    private val VI_NEXT_WORD: Map<String, List<String>> = mapOf(
        "xin" to listOf("chào", "lỗi", "phép"),
        "cảm" to listOf("ơn", "thấy", "xúc"),
        "chào" to listOf("bạn", "buổi", "anh"),
        "tôi" to listOf("là", "đang", "muốn"),
        "mình" to listOf("đang", "muốn", "có"),
        "bạn" to listOf("có", "khỏe", "đang"),
        "không" to listOf("có", "thể", "biết"),
        "rất" to listOf("tốt", "đẹp", "vui"),
        "hôm" to listOf("nay", "qua", "kia"),
        "ngày" to listOf("mai", "mới", "nay"),
        "tiếng" to listOf("Việt", "Anh", "nói"),
        "việt" to listOf("Nam", "nam"),
        "chúc" to listOf("mừng", "ngủ", "bạn"),
        "đang" to listOf("làm", "đi", "ở"),
        "muốn" to listOf("đi", "nói", "học"),
        "bàn" to listOf("phím", "làm", "ghế"),
        "tuyệt" to listOf("vời", "đối"),
        "công" to listOf("việc", "ty", "nghệ"),
        "gia" to listOf("đình", "tăng"),
        "tin" to listOf("nhắn", "tức", "tưởng"),
        "điện" to listOf("thoại", "tử", "năng"),
        "máy" to listOf("tính", "ảnh", "bay"),
        "cà" to listOf("phê", "chua"),
        "sáng" to listOf("nay", "tạo", "sớm"),
        "tối" to listOf("nay", "qua", "đa"),
        "tạm" to listOf("biệt", "thời"),
        "hẹn" to listOf("gặp", "lịch"),
        "gặp" to listOf("lại", "nhau", "bạn"),
    )

    private val EN_NEXT_WORD: Map<String, List<String>> = mapOf(
        "i" to listOf("am", "have", "will"),
        "thank" to listOf("you", "god"),
        "thanks" to listOf("for", "so", "again"),
        "good" to listOf("morning", "night", "job"),
        "how" to listOf("are", "about", "to"),
        "you" to listOf("are", "can", "have"),
        "we" to listOf("are", "can", "will"),
        "they" to listOf("are", "have", "will"),
        "it" to listOf("is", "was", "will"),
        "this" to listOf("is", "was", "will"),
        "have" to listOf("a", "to", "been"),
        "want" to listOf("to", "some", "more"),
        "going" to listOf("to", "home", "out"),
        "see" to listOf("you", "that", "it"),
        "please" to listOf("let", "send", "help"),
        "let" to listOf("me", "us", "it"),
        "nice" to listOf("to", "day", "work"),
        "happy" to listOf("to", "birthday", "day"),
        "in" to listOf("the", "this", "my"),
        "on" to listOf("the", "my", "this"),
        "to" to listOf("the", "be", "do"),
        "for" to listOf("you", "the", "me"),
    )

    // Curated common Vietnamese vocabulary ordered roughly by everyday frequency
    private val VIETNAMESE_WORDS: List<String> = listOf(
        "tôi", "bạn", "mình", "anh", "chị", "em", "chúng", "họ", "nó", "ai",
        "và", "là", "của", "có", "không", "được", "cho", "với", "trong", "này",
        "đó", "kia", "nhưng", "những", "nhiều", "rất", "lắm", "quá", "thật", "luôn",
        "đã", "đang", "sẽ", "vừa", "mới", "cũ", "rồi", "chưa", "nữa", "cũng",
        "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín", "mười",
        "trăm", "nghìn", "triệu", "người", "nhà", "nước", "việc", "làm", "đi", "đến",
        "về", "ra", "vào", "lên", "xuống", "ở", "tại", "từ", "theo", "trên",
        "dưới", "trước", "sau", "giữa", "bên", "ngoài", "gần", "xa", "cùng", "nhau",
        "xin", "chào", "cảm", "ơn", "lỗi", "chúc", "mừng", "tạm", "biệt", "hẹn",
        "gặp", "lại", "nói", "nghe", "xem", "nhìn", "đọc", "viết", "gõ", "gửi",
        "nhận", "học", "chơi", "ăn", "uống", "ngủ", "nghỉ", "mua", "bán", "tìm",
        "kiếm", "biết", "hiểu", "nghĩ", "muốn", "cần", "phải", "nên", "thể", "thích",
        "yêu", "thương", "nhớ", "mong", "chờ", "đợi", "giúp", "đỡ", "hỏi", "trả",
        "lời", "dùng", "sử", "dụng", "mở", "đóng", "bắt", "đầu", "kết", "thúc",
        "xong", "chạy", "đứng", "ngồi", "nằm", "đẹp", "xấu", "tốt", "hay", "dở",
        "vui", "buồn", "khỏe", "mệt", "nhanh", "chậm", "dễ", "khó", "lớn", "nhỏ",
        "cao", "thấp", "dài", "ngắn", "nóng", "lạnh", "sáng", "tối", "đúng", "sai",
        "rõ", "ràng", "mạnh", "yếu", "nhẹ", "nặng", "tuyệt", "vời", "hạnh", "phúc",
        "bình", "thường", "đặc", "biệt", "quan", "trọng", "thông", "minh", "tiện", "lợi",
        "ngày", "đêm", "hôm", "nay", "mai", "qua", "tuần", "tháng", "giờ", "phút",
        "giây", "buổi", "trưa", "chiều", "khuya", "sớm", "muộn", "bây", "lúc", "khi",
        "tiếng", "Việt", "Anh", "Nam", "Hà", "Nội", "Đà", "Nẵng", "Sài", "Gòn",
        "thành", "phố", "đường", "trường", "lớp", "công", "ty", "văn", "phòng", "gia",
        "đình", "bố", "mẹ", "cha", "ông", "bà", "con", "cháu", "thầy", "cô",
        "bàn", "phím", "điện", "thoại", "máy", "tính", "ứng", "dụng", "màn", "hình",
        "giao", "diện", "cài", "đặt", "ngôn", "ngữ", "tùy", "chỉnh", "mặc", "định",
        "tin", "nhắn", "thư", "ảnh", "nhạc", "phim", "sách", "báo", "tiền", "giá",
        "cơm", "phở", "bún", "bánh", "trà", "cà", "phê", "sữa", "thịt", "cá",
        "rau", "trái", "cây", "quán", "tiệm", "chợ", "siêu", "thị", "xe", "tàu",
        "thời", "tiết", "mưa", "nắng", "gió", "biển", "núi", "sông", "hoa", "cỏ",
        "sức", "bệnh", "thuốc", "bác", "sĩ", "đầu", "tư", "kinh", "doanh", "dự",
        "án", "khách", "hàng", "đối", "tác", "tất", "cả", "mọi", "chỉ", "mỗi",
        "nào", "sao", "thế", "vì", "nếu", "thì", "mà", "hoặc", "hay", "như",
        "vậy", "đây", "đấy", "chứ", "nhé", "nha", "ạ", "ơi", "vâng", "dạ",
        "ừ", "được", "thôi", "làm", "gì", "đâu", "bao", "nhiêu", "mấy", "chút",
        "xíu", "thêm", "bớt", "đổi", "chuyển", "xóa", "sửa", "lưu", "tải", "cập",
        "nhật", "phiên", "bản", "hoàn", "tác", "chính", "xác", "tự", "động", "gợi",
        "ý", "từ", "câu", "chữ", "dấu", "cách", "thanh", "hàng", "số", "viền",
        "rung", "nhấn", "chạm", "vuốt", "ngang", "dọc", "trái", "phải", "màu", "sắc",
        "ước", "mơ", "tương", "lai", "hiện", "quá", "khứ", "kết", "quả", "vấn",
        "đề", "ý", "tưởng", "lựa", "chọn", "cảm", "giác", "tình", "thời", "gian",
        "cuộc", "sống", "thế", "giới", "mạng", "tìm", "hiểu", "trao", "cộng", "đồng",
        "du", "lịch", "ẩm", "thực", "thể", "thao", "giải", "trí", "công", "nghệ",
    )

    // Curated common English vocabulary ordered roughly by everyday frequency
    private val ENGLISH_WORDS: List<String> = listOf(
        "the", "be", "to", "of", "and", "a", "in", "that", "have", "I",
        "it", "for", "not", "on", "with", "he", "as", "you", "do", "at",
        "this", "but", "his", "by", "from", "they", "we", "say", "her", "she",
        "or", "an", "will", "my", "one", "all", "would", "there", "their", "what",
        "so", "up", "out", "if", "about", "who", "get", "which", "go", "me",
        "when", "make", "can", "like", "time", "no", "just", "him", "know", "take",
        "people", "into", "year", "your", "good", "some", "could", "them", "see", "other",
        "than", "then", "now", "look", "only", "come", "its", "over", "think", "also",
        "back", "after", "use", "two", "how", "our", "work", "first", "well", "way",
        "even", "new", "want", "because", "any", "these", "give", "day", "most", "us",
        "hello", "hi", "hey", "thanks", "thank", "please", "sorry", "great", "good", "nice",
        "today", "tomorrow", "yesterday", "morning", "afternoon", "evening", "night", "week", "month", "hours",
        "friend", "friends", "family", "home", "house", "school", "office", "phone", "call", "text",
        "message", "email", "send", "reply", "read", "write", "type", "typing", "keyboard", "words",
        "app", "android", "settings", "theme", "light", "dark", "system", "language", "english", "vietnamese",
        "love", "happy", "glad", "excited", "awesome", "amazing", "perfect", "cool", "fine", "okay",
        "sure", "yes", "yeah", "nope", "right", "left", "start", "stop", "help", "need",
        "open", "close", "save", "delete", "clear", "undo", "redo", "edit", "copy", "paste",
        "search", "find", "check", "update", "change", "switch", "swipe", "space", "number", "row",
        "more", "less", "very", "much", "many", "here", "where", "why", "really", "always",
        "never", "sometimes", "maybe", "still", "already", "soon", "later", "before", "while", "between",
        "without", "through", "during", "since", "again", "every", "each", "both", "same", "different",
        "nothing", "something", "everything", "anything", "someone", "everyone", "world", "life", "place", "thing",
        "music", "video", "photo", "camera", "movie", "game", "weather", "rain", "sun", "water",
        "food", "coffee", "tea", "lunch", "dinner", "breakfast", "eat", "drink", "sleep", "play",
        "meeting", "project", "team", "company", "business", "money", "price", "buy", "sell", "order",
        "free", "best", "better", "fast", "slow", "easy", "hard", "big", "small", "long",
        "short", "high", "low", "hot", "cold", "warm", "clean", "simple", "smart", "modern",
        "birthday", "congratulations", "welcome", "goodbye", "bye", "later", "tonight", "weekend", "vacation", "travel",
        "around", "going", "doing", "making", "looking", "coming", "working", "feeling", "trying", "getting",
        "having", "being", "saying", "talking", "waiting", "calling", "sending", "writing", "reading", "using",
        "because", "though", "until", "whether", "actually", "probably", "usually", "especially", "definitely", "exactly",
    )
}
