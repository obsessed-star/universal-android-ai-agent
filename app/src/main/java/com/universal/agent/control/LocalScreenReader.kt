package com.universal.agent.control

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Bundled OCR: pixels stay on device. Only recognized text joins existing screen observations. */
class LocalScreenReader {
    private val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    fun close()=recognizer.close()
    suspend fun read(bitmap:Bitmap):JSONArray=suspendCancellableCoroutine { continuation ->
        val task=recognizer.process(InputImage.fromBitmap(bitmap,0))
        task.addOnSuccessListener { result ->
            val rows=OcrTextBlocks.rows(result.textBlocks.map { block -> block.lines.mapNotNull {line ->
                line.boundingBox?.let {b->OcrTextBlocks.Line(line.text,b.left,b.top,b.right,b.bottom)}
            }})
            if(continuation.isActive) continuation.resume(rows)
        }.addOnFailureListener { if(continuation.isActive) continuation.resumeWithException(IllegalStateException("Yerel ekran okuması başarısız",it)) }
            .addOnCompleteListener { bitmap.recycle() }
    }
}
