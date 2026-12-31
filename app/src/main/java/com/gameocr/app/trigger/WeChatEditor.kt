package com.gameocr.app.trigger

import android.accessibilityservice.InputMethod
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.SurroundingText
import androidx.annotation.RequiresApi
import com.gameocr.app.translate.InputTranslationAppPolicy.WECHAT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

interface InputEditor {
    suspend fun replace(original: FocusedInputDescriptor, replacement: String): FocusedInputReplaceResult
    suspend fun verify(expected: String): Boolean
}

internal object WeChatEditorPolicy {
    const val LIMIT = 8192

    fun allows(type: Int): Boolean =
        type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            type and InputType.TYPE_MASK_VARIATION !in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            )

    // -1 is an unknown absolute offset. Treat this as a candidate, never proof of full text.
    fun readable(offset: Int, length: Int, start: Int, end: Int): Boolean =
        offset in -1..0 && length in 0 until LIMIT && start in 0..length && end in 0..length

    fun selected(text: String, original: String, start: Int, end: Int): Boolean =
        text == original && text.isNotBlank() && minOf(start, end) == 0 && maxOf(start, end) == text.length
}

/** One explicit input-translation request. No reads in accessibility or IME callbacks. */
@RequiresApi(33)
internal class WeChatEditor private constructor(
    private val service: GameOcrAccessibilityService,
    private val method: InputMethod,
    private val info: EditorInfo,
    private val window: Int,
) : InputEditor {
    companion object {
        private const val TAG = "WeChatInput"

        private fun unavailable(reason: String): FocusedInputCaptureResult.Error {
            Timber.tag(TAG).w("capture unavailable: %s", reason)
            return FocusedInputCaptureResult.Error(FocusedInputReadError.NO_FOCUSED_INPUT)
        }

        suspend fun capture(service: GameOcrAccessibilityService): FocusedInputCaptureResult {
            val method = service.inputMethod ?: return unavailable("no input method")
            val info = method.currentInputEditorInfo ?: return unavailable("no editor")
            val root = service.rootInActiveWindow ?: return unavailable("no active window")
            Timber.tag(TAG).i("editor started=%b editorWeChat=%b windowWeChat=%b",
                method.currentInputStarted, info.packageName == WECHAT, root.packageName?.toString() == WECHAT)
            if (info.packageName != WECHAT) return unavailable("editor package mismatch")
            if (root.packageName?.toString() != WECHAT) return unavailable("window package mismatch")
            if (!WeChatEditorPolicy.allows(info.inputType)) {
                Timber.tag(TAG).w("capture rejected: protected or non-text editor")
                return FocusedInputCaptureResult.Error(FocusedInputReadError.PASSWORD)
            }
            val editor = WeChatEditor(service, method, info, root.windowId)
            val snapshot = editor.read("capture") ?: return unavailable("incomplete or unavailable text")
            val text = snapshot.text.toString()
            if (text.isBlank()) {
                Timber.tag(TAG).w("capture returned blank text")
                return FocusedInputCaptureResult.Error(FocusedInputReadError.EMPTY)
            }
            if (snapshot.offset == -1) {
                if (editor.selectAllAndConfirm(text, "capture") == null) return unavailable("full text not confirmed")
                // Only restore the old selection after proving both snapshots cover the same text.
                val input = editor.connection("restore-selection") ?: return unavailable("editor changed")
                input.setSelection(snapshot.selectionStart, snapshot.selectionEnd)
            }
            Timber.tag(TAG).i("capture ready")
            return FocusedInputCaptureResult.Ready(
                FocusedInputDescriptor(
                    packageName = WECHAT, windowId = root.windowId, viewId = info.fieldId.toString(),
                    className = null, left = 0, top = 0, right = 0, bottom = 0,
                    text = text, focused = true, editable = true, supportsSetText = false, password = false,
                ),
                editor,
            )
        }
    }

    private fun connection(stage: String): InputMethod.AccessibilityInputConnection? {
        fun stopped(reason: String): Nothing? {
            Timber.tag(TAG).w("stage=%s connection unavailable: %s", stage, reason)
            return null
        }
        if (service.inputMethod !== method) return stopped("method changed")
        if (!method.currentInputStarted) return stopped("input not started")
        if (method.currentInputEditorInfo !== info) return stopped("editor changed")
        if (info.packageName != WECHAT || !WeChatEditorPolicy.allows(info.inputType)) return stopped("editor ineligible")
        val root = service.rootInActiveWindow ?: return stopped("no active window")
        if (root.windowId != window || root.packageName?.toString() != WECHAT) return stopped("window changed")
        return method.currentInputConnection ?: stopped("no input connection")
    }

    private suspend fun read(stage: String): SurroundingText? {
        val input = connection(stage) ?: return null
        val value = withContext(Dispatchers.IO) {
            input.getSurroundingText(WeChatEditorPolicy.LIMIT, WeChatEditorPolicy.LIMIT, 0)
        }
        if (value == null) {
            Timber.tag(TAG).w("stage=%s surrounding text unavailable", stage)
            return null
        }
        if (connection("$stage-after-read") == null) return null
        if (!WeChatEditorPolicy.readable(value.offset, value.text.length, value.selectionStart, value.selectionEnd)) {
            Timber.tag(TAG).w("stage=%s incomplete bounds unknownOffset=%b missingPrefix=%b atLimit=%b",
                stage, value.offset < 0, value.offset > 0, value.text.length >= WeChatEditorPolicy.LIMIT)
            return null
        }
        return value
    }

    private suspend fun selectAllAndConfirm(expected: String, stage: String): SurroundingText? {
        val input = connection("$stage-select-all") ?: return null
        // Ask the editor to select its entire buffer, not just the length of a possibly partial snapshot.
        input.performContextMenuAction(android.R.id.selectAll)
        repeat(3) { attempt ->
            if (attempt > 0) kotlinx.coroutines.delay(50)
            val selected = read("$stage-readback") ?: return null
            if (selected.text.toString() != expected) {
                Timber.tag(TAG).w("stage=%s select-all text mismatch", stage)
                return null
            }
            if (WeChatEditorPolicy.selected(selected.text.toString(), expected, selected.selectionStart, selected.selectionEnd)) {
                Timber.tag(TAG).i("stage=%s select-all confirmed", stage)
                return selected
            }
        }
        Timber.tag(TAG).w("stage=%s select-all not confirmed", stage)
        return null
    }

    override suspend fun replace(original: FocusedInputDescriptor, replacement: String): FocusedInputReplaceResult {
        val changed = FocusedInputReplaceResult.TARGET_CHANGED
        val before = read("before-selection") ?: return changed
        if (before.text.toString() != original.text) {
            Timber.tag(TAG).w("original changed before selection")
            return changed
        }
        val selected = if (before.offset == -1) {
            selectAllAndConfirm(original.text, "replace") ?: return changed
        } else {
            val input = connection("select") ?: return changed
            input.setSelection(0, original.text.length)
            read("confirm-selection")?.takeIf { it.offset == 0 } ?: return changed
        }
        if (!WeChatEditorPolicy.selected(
                selected.text.toString(), original.text, selected.selectionStart, selected.selectionEnd,
            )
        ) {
            Timber.tag(TAG).w("selection not confirmed")
            return if (selected.text.toString() == original.text) FocusedInputReplaceResult.ACTION_REJECTED else changed
        }
        val current = connection("commit") ?: return changed
        current.commitText(replacement, 1, null)
        Timber.tag(TAG).i("commit requested")
        return FocusedInputReplaceResult.ACTION_ACCEPTED
    }

    override suspend fun verify(expected: String): Boolean {
        val matches = read("verify")?.text?.toString() == expected
        Timber.tag(TAG).i("verification matched=%b", matches)
        return matches
    }
}
