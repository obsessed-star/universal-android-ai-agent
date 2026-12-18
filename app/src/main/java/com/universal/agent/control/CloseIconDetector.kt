package com.universal.agent.control

/** Conservative white diagonal-X candidates in an explicitly requested top-right crop.
 * Shape only: never proves button semantics or successful dismissal. */
object CloseIconDetector {
    data class Icon(val x:Int,val y:Int,val score:Double,val width:Int=0,val height:Int=0)
    fun find(width:Int,height:Int,pixels:IntArray,allowWarm:Boolean=false):List<Icon> {
        require(width>0 && height>0 && pixels.size==width*height)
        val mask=BooleanArray(pixels.size) {i->
            val p=pixels[i];val r=(p ushr 16) and 255;val g=(p ushr 8) and 255;val b=p and 255
            (minOf(r,g,b)>=180 && maxOf(r,g,b)-minOf(r,g,b)<=55) ||
                (allowWarm && r>=190 && g>=170 && b>=90 && r>=b && kotlin.math.abs(r-g)<=75)
        }
        val queue=IntArray(pixels.size);val found=mutableListOf<Icon>()
        for(start in mask.indices) {
            if(!mask[start]) continue
            var head=0;var tail=1;queue[0]=start;mask[start]=false
            var left=width;var top=height;var right=0;var bottom=0
            while(head<tail) {
                val i=queue[head++];val x=i%width;val y=i/width
                left=minOf(left,x);right=maxOf(right,x);top=minOf(top,y);bottom=maxOf(bottom,y)
                for(dy in -1..1) for(dx in -1..1) {
                    val nx=x+dx;val ny=y+dy
                    if(nx !in 0 until width || ny !in 0 until height) continue
                    val next=ny*width+nx
                    if(mask[next]) {mask[next]=false;queue[tail++]=next}
                }
            }
            val w=right-left+1;val h=bottom-top+1
            if(minOf(w,h)<12 || maxOf(w,h)>80 || w.toDouble()/h !in 0.7..1.4) continue
            val centerX=(left+right)/2;val centerY=(top+bottom)/2
            // A navigation close is in the upper half; ignore lower name/text rows.
            if(centerY>height/2) continue
            val fill=tail.toDouble()/(w*h)
            if(fill !in 0.15..0.65) continue
            var diagonal=0;val arms=IntArray(4)
            for(k in 0 until tail) {
                val x=(queue[k]%width-left).toDouble()/(w-1);val y=(queue[k]/width-top).toDouble()/(h-1)
                if(minOf(kotlin.math.abs(x-y),kotlin.math.abs(x+y-1))<0.18) diagonal++
                if(x<0.3 && y<0.3) arms[0]++
                if(x>0.7 && y<0.3) arms[1]++
                if(x<0.3 && y>0.7) arms[2]++
                if(x>0.7 && y>0.7) arms[3]++
            }
            val score=diagonal.toDouble()/tail
            if(score>=0.82 && arms.all {it>=maxOf(2,tail/25)}) found.add(Icon(centerX,centerY,score,w,h))
        }
        return found
    }
}
