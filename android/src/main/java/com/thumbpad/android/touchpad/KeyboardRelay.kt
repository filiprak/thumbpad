package com.thumbpad.android.touchpad

import com.thumbpad.core.protocol.KeyCode

/** Where typed input goes (the PC). */
interface KeyOutput {
    fun text(text: String)
    fun key(key: KeyCode)
}

/**
 * Turns what the phone's keyboard (IME) does into keystrokes on the PC. The PC is the editor:
 * text goes out as soon as it is typed. A word the keyboard is still composing (suggestions,
 * swipe typing, autocorrect) is shown on the PC as typed, and when the keyboard changes it, only
 * the difference is sent: backspaces over what changed, then the new ending.
 * Pure logic: no Android types.
 */
class KeyboardRelay(private val out: KeyOutput) {
    /** What the PC shows of the word being composed (it sits right before the PC's cursor). */
    private var composing = ""

    /** Final text (a key, a picked suggestion, the end of a word): replaces the composing word. */
    fun commitText(text: String) {
        replaceComposing(text)
        composing = ""
    }

    /** The keyboard's current guess for the word being typed. */
    fun setComposingText(text: String) {
        replaceComposing(text)
        composing = text
    }

    /** The composing word is final as it stands (already on the PC). */
    fun finishComposing() {
        composing = ""
    }

    /** Backspace [before] characters and Delete [after] characters around the cursor. */
    fun delete(before: Int, after: Int) {
        composing = ""
        repeat(before.coerceIn(0, MAX_DELETE)) { out.key(KeyCode.Backspace) }
        repeat(after.coerceIn(0, MAX_DELETE)) { out.key(KeyCode.Delete) }
    }

    /** A key press (Enter, arrows, a hardware keyboard): the composing word stays as it is. */
    fun key(key: KeyCode) {
        composing = ""
        out.key(key)
    }

    private fun replaceComposing(new: String) {
        val common = composing.commonPrefixWith(new)
        repeat(composing.codePointCount(common.length, composing.length)) { out.key(KeyCode.Backspace) }
        val rest = new.substring(common.length)
        if (rest.isNotEmpty()) out.text(rest)
    }

    private companion object {
        /** Keyboards sometimes ask to delete "everything" (Int.MAX_VALUE): we can't know what that is. */
        const val MAX_DELETE = 64
    }
}
