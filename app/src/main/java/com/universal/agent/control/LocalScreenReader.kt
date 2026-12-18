package com.universal.agent.control

import android.graphics.Bitmap
import com.universal.agent.core.RewardLobbyRoutes
import com.universal.agent.core.RewardTaskRows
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
    suspend fun read(bitmap:Bitmap, readRewardCategories:Boolean=false, dailyTitles:Set<String>?=null, capture: ((Bitmap)->Unit)? = null):JSONArray=suspendCancellableCoroutine { continuation ->
        val task=recognizer.process(InputImage.fromBitmap(bitmap,0))
        task.addOnSuccessListener { result ->
            val rows=OcrTextBlocks.rows(result.textBlocks.map { block -> block.lines.mapNotNull {line ->
                line.boundingBox?.let {b->OcrTextBlocks.Line(line.text,b.left,b.top,b.right,b.bottom)}
            }})
            val pixels=IntArray(bitmap.width*bitmap.height)
            bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
            if(readRewardCategories) RewardLobbyRoutes.annotate(bitmap.width,bitmap.height,rows)
            RewardPixels.annotate(bitmap.width,bitmap.height,pixels,rows,readRewardCategories)
            ReplyClosePixels.annotate(bitmap.width,bitmap.height,pixels,rows)
            ReplyReasonPixels.annotate(bitmap.width,bitmap.height,pixels,rows)
            PromotionClosePixels.annotate(bitmap.width,bitmap.height,pixels,rows)
            if (readRewardCategories) {
                RewardShopSelectionPixels.annotate(bitmap.width,bitmap.height,pixels,rows)
                DailySurprisePixels.annotate(bitmap.width,bitmap.height,pixels,rows,dailyTitles ?: setOf("gunluk surpriz","daily surprise"))
                RewardTaskRows.annotatePointCollectionRoute(bitmap.width,bitmap.height,rows)
                RewardCategoryPixels.annotate(bitmap.width,bitmap.height,pixels,rows)
                RewardResourcePixels.annotate(bitmap.width,bitmap.height,pixels,rows)
                RewardMailboxPixels.annotate(bitmap.width,bitmap.height,pixels,rows)
                BangBangCard.annotate(bitmap.width,bitmap.height,pixels,rows)
                if (continuation.isActive) capture?.invoke(bitmap)
            }
            if(continuation.isActive) continuation.resume(rows)
        }.addOnFailureListener { if(continuation.isActive) continuation.resumeWithException(IllegalStateException("Could not read the screen on this device.",it)) }
            .addOnCompleteListener { bitmap.recycle() }
    }
}
