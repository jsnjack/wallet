package io.github.jsnjack.wallet.platform

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.jsnjack.wallet.LOG_TAG
import io.github.jsnjack.wallet.core.ScreenshotBounds
import io.github.jsnjack.wallet.core.ScreenshotLine
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/** Recognizes lines locally and keeps their positions so inbox text stays out of the return. */
object ReturnImageText {
    /** Reads the image in memory. An OCR failure leaves only the barcode available to save. */
    suspend fun lines(bitmap: Bitmap): List<ScreenshotLine> = try {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val result = try {
            // Hold the bitmap until ML Kit finishes even if the caller is cancelled.
            suspendCoroutine<Text> { continuation ->
                client.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener { task ->
                    if (task.isSuccessful) continuation.resume(task.result)
                    else continuation.resumeWithException(task.exception ?: IllegalStateException("OCR was cancelled"))
                }
            }
        } finally {
            client.close()
        }
        result.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                line.boundingBox?.let { box -> ScreenshotLine(line.text, ScreenshotBounds(box.left, box.top, box.right, box.bottom)) }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(LOG_TAG, "return text recognition failed: ${e::class.simpleName}")
        emptyList()
    }
}
