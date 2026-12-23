package com.youssef.yawmiyat

/** Layout direction for one run of text: the first strong character decides, and
 *  a run with none (an empty line, digits only) follows the app's own direction.
 *  Pure, so both cases are unit-tested. */
object TextDir {
    const val LTR = 0
    const val RTL = 1

    /** LTR/RTL from the first strong character, or null when the text has none. */
    fun firstStrong(s: CharSequence): Int? {
        for (c in s) {
            when (Character.getDirectionality(c)) {
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return LTR
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return RTL
            }
        }
        return null
    }

    fun of(s: CharSequence, appDir: Int): Int = firstStrong(s) ?: appDir
}
