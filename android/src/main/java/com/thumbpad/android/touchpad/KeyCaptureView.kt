package com.thumbpad.android.touchpad

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.thumbpad.core.protocol.KeyCode

/**
 * An invisible text editor for the phone's keyboard: everything typed into it goes to [relay]
 * (and on to the PC) instead of staying on the phone. It holds no text, so the keyboard has
 * nothing to show suggestions from beyond the current word.
 */
class KeyCaptureView(context: Context, private val relay: KeyboardRelay) : View(context) {
    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onCheckIsTextEditor() = true

    // One pixel and draws nothing: a plain View would fill whatever it is offered, and Android
    // gives no focus (so no keyboard) to a view without size
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(1, 1)

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        // Enter types a newline (Enter on the PC) rather than closing the keyboard
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION
        outAttrs.initialSelStart = 0
        outAttrs.initialSelEnd = 0
        return Connection()
    }

    fun show() {
        requestFocus()
        // Unlike InputMethodManager.showSoftInput, this waits until the keyboard is connected
        // to the newly focused view
        insets()?.show(WindowInsetsCompat.Type.ime())
    }

    fun hide() {
        insets()?.hide(WindowInsetsCompat.Type.ime())
        clearFocus()
    }

    private fun insets(): WindowInsetsControllerCompat? {
        val window = (context as? Activity)?.window ?: return null
        return WindowInsetsControllerCompat(window, this)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = forward(event) || super.onKeyDown(keyCode, event)

    /** A key event from the keyboard (or a hardware one): true if it went to the PC. */
    private fun forward(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return mapKey(event.keyCode) != null || event.unicodeChar != 0
        val key = mapKey(event.keyCode)
        if (key != null) {
            relay.key(key)
            return true
        }
        val char = event.unicodeChar
        if (char != 0 && event.keyCode != KeyEvent.KEYCODE_BACK) {
            relay.commitText(String(Character.toChars(char)))
            return true
        }
        return false
    }

    private inner class Connection : BaseInputConnection(this, false) {
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            relay.commitText(text?.toString().orEmpty())
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            relay.setComposingText(text?.toString().orEmpty())
            return true
        }

        override fun finishComposingText(): Boolean {
            relay.finishComposing()
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            relay.delete(beforeLength, afterLength)
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
            relay.delete(beforeLength, afterLength)
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            forward(event)
            return true
        }

        // There is no text here to recompose or to capitalize after
        override fun setComposingRegion(start: Int, end: Int) = false
        override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence = ""
        override fun getTextAfterCursor(length: Int, flags: Int): CharSequence = ""
        override fun getCursorCapsMode(reqModes: Int) = 0
    }

    private companion object {
        fun mapKey(keyCode: Int): KeyCode? = when (keyCode) {
            KeyEvent.KEYCODE_DEL -> KeyCode.Backspace
            KeyEvent.KEYCODE_FORWARD_DEL -> KeyCode.Delete
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> KeyCode.Enter
            KeyEvent.KEYCODE_TAB -> KeyCode.Tab
            KeyEvent.KEYCODE_ESCAPE -> KeyCode.Escape
            KeyEvent.KEYCODE_DPAD_LEFT -> KeyCode.Left
            KeyEvent.KEYCODE_DPAD_RIGHT -> KeyCode.Right
            KeyEvent.KEYCODE_DPAD_UP -> KeyCode.Up
            KeyEvent.KEYCODE_DPAD_DOWN -> KeyCode.Down
            KeyEvent.KEYCODE_MOVE_HOME -> KeyCode.Home
            KeyEvent.KEYCODE_MOVE_END -> KeyCode.End
            KeyEvent.KEYCODE_PAGE_UP -> KeyCode.PageUp
            KeyEvent.KEYCODE_PAGE_DOWN -> KeyCode.PageDown
            else -> null
        }
    }
}
