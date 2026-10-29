package com.universal.agent.control

/** Read-only magnification regions, never assumed tap positions or game routes. */
object NavigationCrop {
    val corners=setOf("top_left","top_right","bottom_left","bottom_right","left_edge")
    fun bounds(corner:String,width:Int,height:Int):List<Int> {
        require(corner in corners && width>0 && height>0)
        if(corner=="left_edge") return listOf(0,0,maxOf(1,width*2/5),height)
        val w=maxOf(1,width*2/5);val h=maxOf(1,height*3/10)
        val left=if(corner.endsWith("right")) width-w else 0
        val top=if(corner.startsWith("bottom")) height-h else 0
        return listOf(left,top,left+w,top+h)
    }
}
