package axiom.lite.app.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Where a page of the guided start stands: the steps ([names]: page, title, done or now or open), the step before and after it ("": there is none), its sentence, and [on]: this very thing runs. */
class Walk(val names: List<Triple<String, String, String>>, val n: Int, val back: String, val next: String, val say: String, val on: Boolean)

/**
 * The guided start, which he can open at any time after the first setup. Its steps are pages of the server (axiomlite/guided_start.py) with a [Walk] beside them. Nothing is decided or kept here but the place he is
 * at: every start goes through the form, the card and the finger that this thing has anyway.
 */
object Guide {
    const val KEY = "guide"

    /** It lies over everything, like the first setup. */
    var open by mutableStateOf(false)
        private set
    var at by mutableStateOf(KEY)
        private set

    /** Which way the page turns. */
    var deeper = true
        private set

    /** He comes from the end of the first setup: the server is only just making these pages, so one that is missing is on its way. */
    var soon by mutableStateOf(false)
        private set

    /** Where he was, when he went away with "Later". */
    fun start() {
        if (open) return
        deeper = true
        open = true
    }

    /** From the end of the first setup, always at its beginning. */
    fun first() {
        clear()
        soon = true
        start()
    }

    fun waited() {
        soon = false
    }

    fun go(k: String, deeper: Boolean = true) {
        this.deeper = deeper
        at = k
    }

    fun later() {
        open = false
    }

    /** At the end. The next time it begins at its beginning. */
    fun finish() {
        clear()
    }

    fun clear() {
        open = false
        soon = false
        at = KEY
    }
}
