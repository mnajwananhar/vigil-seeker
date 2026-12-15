package com.vigilseeker.app.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.vigilseeker.app.assist.AssistScreenScanner

/**
 * Single modular clipboard utility shared across every VIGIL screen, sheet, and overlay.
 * Replaces scattered `getSystemService(Context.CLIPBOARD_SERVICE)` calls with null-safe
 * copy/paste, optional tactile haptic confirmation, and invisible Unicode sanitization.
 */
object VigilClipboard {

    fun copy(
        context: Context,
        label: String,
        text: String,
        haptic: Boolean = true,
    ): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        return runCatching {
            cm.setPrimaryClip(ClipData.newPlainText(label, clean))
            if (haptic) HapticEngine.pulseTick(context)
            true
        }.getOrDefault(false)
    }

    fun readText(context: Context): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
        val raw = runCatching {
            cm.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
        }.getOrNull().orEmpty()
        return AssistScreenScanner.sanitizeInvisibleChars(raw).trim()
    }
}
