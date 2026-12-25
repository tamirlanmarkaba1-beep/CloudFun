package com.tomatik.blisstranscript

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Пункт «blissTranscript» в меню выделенного текста. */
class ProcessTextActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        if (text.isNullOrEmpty()) return finish()
        val prefs = Prefs(this)
        if (!intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)) {
            val res = Ciphers.safe(Ciphers.byId(prefs.cipherId), text, prefs.params, false)
            if (res == null) Toast.makeText(this, "Не получилось зашифровать", Toast.LENGTH_SHORT).show()
            else setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, res))
            return finish()
        }
        val best = Ciphers.auto(text, prefs.params).firstOrNull()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(best?.first ?: "Не распознано")
            .setMessage(best?.second ?: "")
            .setPositiveButton("Копировать") { _, _ ->
                best?.let {
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("bliss", it.second))
                }
            }
            .setNegativeButton("Закрыть", null)
            .setOnDismissListener { finish() }
            .show()
    }
}
