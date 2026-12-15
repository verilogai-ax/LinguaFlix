package app.linguaflix.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts

/** Getting subtitle bytes in: the file picker (opens in Download) and files shared from other apps. */
object SubtitleImport {
    private const val MAX_BYTES = 20 * 1024 * 1024

    /** The phone's Download folder, where browsers save subtitle files. */
    val DOWNLOADS: Uri by lazy { DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download") }

    /** File picker that starts in the Download folder (the system ignores this if it can't). */
    class OpenInDownloads : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>): Intent =
            super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, DOWNLOADS)
    }

    data class Picked(val name: String, val bytes: ByteArray)

    /** Reads a picked or shared file; null if it can't be opened or is too big. Call off the main thread. */
    fun read(context: Context, uri: Uri): Picked? = runCatching {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: ""
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_BYTES) return@runCatching null
            }
            out.toByteArray()
        } ?: return@runCatching null
        Picked(name, bytes)
    }.getOrNull()

    /** Some apps share the subtitle as text, not as a file. Only text that has subtitle timing counts. */
    fun fromSharedText(text: String?): Picked? {
        if (text == null) return null
        val looksLikeSubtitle = text.contains("-->") || text.contains("<sami", ignoreCase = true)
        return if (looksLikeSubtitle) Picked("shared.srt", text.toByteArray(Charsets.UTF_8)) else null
    }

    /** The real cause of a failure, e.g. "PatternSyntaxException: …", so a user can send it to us. */
    fun describe(t: Throwable): String {
        var root = t
        while (root.cause != null && root.cause !== root) root = root.cause!!
        val name = if (root === t) t.javaClass.simpleName else "${t.javaClass.simpleName} ← ${root.javaClass.simpleName}"
        return listOfNotNull(name, root.message?.take(120)).joinToString(": ")
    }
}
