package org.darkbloom.keyboard

import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection

class DarkbloomImeService : InputMethodService(), KeyboardView.Actions {
    private var keyboard: KeyboardView? = null

    override fun onEvaluateFullscreenMode(): Boolean = false

    // Высоту задаёт сама KeyboardView в onMeasure: layoutParams здесь система всё равно игнорирует
    override fun onCreateInputView(): View = KeyboardView(this, this).also { keyboard = it }

    override fun onKey(value: String) {
        currentInputConnection?.commitText(value, 1)
    }

    override fun onBackspace() {
        // Нормально удаляет выделение и эмодзи (суррогатные пары)
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    override fun onEnter() {
        val options = currentInputEditorInfo?.imeOptions ?: 0
        val action = options and EditorInfo.IME_MASK_ACTION
        val noAction = (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val hasAction = action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        if (!noAction && hasAction) {
            currentInputConnection?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    override fun onSuggestion(word: String) {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        ic.deleteSurroundingText(wordBoundaryLength(ic), 0)
        ic.commitText("$word ", 1)
        ic.endBatchEdit()
    }

    override fun onHide() {
        requestHideSelf(0)
    }

    private fun wordBoundaryLength(ic: InputConnection): Int {
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        return before.takeLastWhile { it.isLetter() }.length
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        keyboard?.resetShift()
    }
}
