package com.lorenzomarci.sosring

/** The longest wording that fits on one line of the notification. */
object NoticeText {
    /** [several]: "Several contacts". A single person's name may still be too long: the view then cuts its end. */
    fun names(names: List<String>, several: String, fits: (String) -> Boolean): String {
        val first = names.firstOrNull() ?: return ""
        if (names.size == 1) return if (fits(first)) first else initial(first)
        val others = ", +${names.size - 1}"
        return listOf(names.joinToString(", "), first + others, initial(first) + others).firstOrNull(fits) ?: several
    }

    /** "Camille DURAND" gives "C. DURAND"; a single word or a phone number stays as it is. */
    fun initial(name: String): String {
        val words = name.trim().split(Regex("\\s+"), limit = 2)
        return if (words.size < 2 || !words[0].first().isLetter()) name else "${words[0].first().uppercaseChar()}. ${words[1]}"
    }
}
