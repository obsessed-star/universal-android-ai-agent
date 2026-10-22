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
            val rows=JSONArray();val occurrences=mutableMapOf<String,Int>()
            result.textBlocks.flatMap { it.lines }.sortedWith(compareBy({it.boundingBox?.top ?: 0},{it.boundingBox?.left ?: 0})).take(80).forEach { line ->
                val bounds=line.boundingBox ?: return@forEach
                val text=line.text.trim().take(160)
                if(text.isBlank() || bounds.isEmpty) return@forEach
                val hash=Integer.toUnsignedString(text.hashCode(),16)
                val occurrence=occurrences.getOrDefault(hash,0);occurrences[hash]=occurrence+1
                val id="ocr.$hash.$occurrence"
                rows.put(JSONObject().put("id",id).put("actionId",id).put("text",text).put("description","")
                    .put("source","ocr").put("viewId","").put("clickable",false).put("editable",false).put("password",false)
                    .put("bounds",JSONArray(listOf(bounds.left,bounds.top,bounds.right,bounds.bottom))))
            }
            if(continuation.isActive) continuation.resume(rows)
        }.addOnFailureListener { if(continuation.isActive) continuation.resumeWithException(IllegalStateException("Yerel ekran okuması başarısız",it)) }
            .addOnCompleteListener { bitmap.recycle() }
    }
}
