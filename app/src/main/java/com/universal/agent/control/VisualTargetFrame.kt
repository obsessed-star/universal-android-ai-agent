package com.universal.agent.control

/** In-memory reference only: never serialized into model input or persisted. */
data class VisualTargetFrame(val pkg:String,val window:Int,val width:Int,val height:Int,val cols:Int,val rows:Int,val pixels:IntArray) {
    data class Difference(val samples:Int,val meanDelta:Double,val changedFraction:Double) {
        val matches:Boolean get()=samples>=25 && meanDelta<=8.0 && changedFraction<=0.08
    }
    fun matchesTarget(current:VisualTargetFrame,x:Int,y:Int):Boolean = difference(current,x,y)?.matches==true
    fun difference(current:VisualTargetFrame,x:Int,y:Int):Difference? {
        if(pkg!=current.pkg || window!=current.window || width!=current.width || height!=current.height || cols!=current.cols || rows!=current.rows) return null
        if(x !in 0 until width || y !in 0 until height) return null
        // Compare a local 96px square; moving backgrounds elsewhere cannot invalidate a fixed icon.
        val left=((x-48).coerceAtLeast(0)*cols/width);val right=((x+48).coerceAtMost(width-1)*cols/width)
        val top=((y-48).coerceAtLeast(0)*rows/height);val bottom=((y+48).coerceAtMost(height-1)*rows/height)
        var total=0L;var changed=0;var count=0
        for(row in top..bottom) for(col in left..right) {
            val a=pixels[row*cols+col];val b=current.pixels[row*cols+col]
            val diff=(kotlin.math.abs(((a ushr 16) and 255)-((b ushr 16) and 255))+
                kotlin.math.abs(((a ushr 8) and 255)-((b ushr 8) and 255))+kotlin.math.abs((a and 255)-(b and 255)))/3
            total+=diff;if(diff>35) changed++;count++
        }
        return if(count==0) null else Difference(count,total.toDouble()/count,changed.toDouble()/count)
    }
}
