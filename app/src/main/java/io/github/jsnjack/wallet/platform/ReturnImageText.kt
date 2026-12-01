package io.github.jsnjack.wallet.platform

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.jsnjack.wallet.LOG_TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

object ReturnImageText {
    /** Null when the phone cannot read the text yet, an empty string when the image has no text. */
    suspend fun read(context: Context, uri: Uri, rightEmailPane: Boolean): String? = try {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            if (withTimeoutOrNull(45_000) { install(context, recognizer) } == true) {
                val bitmap = decodeCodeImage(context, uri)
                try {
                    // A tablet can show the inbox on the left of the open Gmail message.
                    val left = if (rightEmailPane) bitmap.width * 3 / 8 else 0
                    val message = if (left == 0) bitmap else Bitmap.createBitmap(bitmap, left, 0, bitmap.width - left, bitmap.height)
                    try {
                        // Keep the bitmap alive until the native task returns, also when the form closes.
                        suspendCoroutine { continuation ->
                            recognizer.process(InputImage.fromBitmap(message, 0)).addOnCompleteListener { task ->
                                if (task.isSuccessful) continuation.resume(task.result.text)
                                else continuation.resumeWithException(task.exception ?: IllegalStateException("Text recognition stopped"))
                            }
                        }
                    } finally {
                        if (message !== bitmap) message.recycle()
                    }
                } finally {
                    bitmap.recycle()
                }
            } else null
        } finally {
            recognizer.close()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(LOG_TAG, "screenshot text unavailable: ${e::class.simpleName}")
        null
    }

    private suspend fun install(context: Context, recognizer: TextRecognizer): Boolean {
        val installer = ModuleInstall.getClient(context)
        if (installer.areModulesAvailable(recognizer).awaitResult().areModulesAvailable()) return true
        val complete = CompletableDeferred<Boolean>()
        val listener = InstallStatusListener { update ->
            when (update.installState) {
                InstallState.STATE_COMPLETED -> complete.complete(true)
                InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> complete.complete(false)
            }
        }
        val request = ModuleInstallRequest.newBuilder().addApi(recognizer).setListener(listener).build()
        return try {
            installer.installModules(request).awaitResult().areModulesAlreadyInstalled() || complete.await()
        } finally {
            installer.unregisterListener(listener)
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (task.isSuccessful) continuation.resume(task.result)
            else continuation.resumeWithException(task.exception ?: IllegalStateException("Text model installation stopped"))
        }
    }
}
