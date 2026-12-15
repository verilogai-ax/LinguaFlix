package app.linguaflix.translate

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Google ML Kit on-device translation (free, no key). Models download once, then work offline. */
class MlKitTranslator(lang: String) {
    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(
                when (lang) {
                    "ja" -> TranslateLanguage.JAPANESE
                    "zh" -> TranslateLanguage.CHINESE
                    else -> TranslateLanguage.ENGLISH
                },
            )
            .setTargetLanguage(TranslateLanguage.KOREAN)
            .build(),
    )

    /** Downloads the source and Korean models if needed (any network). */
    suspend fun prepare() { translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await() }

    suspend fun translate(text: String): String = translator.translate(text).await()

    fun close() = translator.close()

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}
