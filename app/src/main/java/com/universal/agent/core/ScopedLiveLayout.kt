package com.universal.agent.core

import com.universal.agent.control.AgentAccessibilityService
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

/** Local synthetic visual layout. This renderer has no input for raw pixels, text, or app resources. */
internal object ScopedLiveLayout {
    data class Region(val left:Int,val top:Int,val right:Int,val bottom:Int)
    data class Geometry(val width:Int,val height:Int,val regions:List<Region>)

    class Grant(private val allowed:ScopedImageGrant.Scope) {
        private var stopped=false
        val active get() = !stopped
        fun stop() { stopped=true }
        fun frame(scope:ScopedImageGrant.Scope, allowedWindow:Boolean, observed:JSONObject):JSONObject? {
            if (stopped) return null
            if(scope!=allowed || !allowedWindow || observed.optString("package")!=scope.pkg ||
                observed.optInt("windowId",-1)!=scope.window || !LocalScreenshot.eligible(observed)) {
                stop()
                return null
            }
            return render(geometry(observed) ?: return null)
        }
    }

    fun geometry(screen:JSONObject):Geometry? {
        val width=screen.optInt("width"); val height=screen.optInt("height")
        if (width !in 16..10_000 || height !in 16..10_000) return null
        val nodes=screen.optJSONArray("nodes") ?: return null
        val regions=(0 until minOf(nodes.length(),180)).mapNotNull { index ->
            val node=nodes.optJSONObject(index) ?: return@mapNotNull null
            if (node.optString("source").isNotBlank() || !node.optBoolean("clickable") ||
                node.optBoolean("editable") || node.optBoolean("password")) return@mapNotNull null
            val b=node.optJSONArray("bounds") ?: return@mapNotNull null
            if (b.length()!=4) return@mapNotNull null
            val l=b.optInt(0).coerceIn(0,width);val t=b.optInt(1).coerceIn(0,height)
            val r=b.optInt(2).coerceIn(0,width);val d=b.optInt(3).coerceIn(0,height)
            Region(l,t,r,d).takeIf {r>l && d>t}
        }.distinct()
        return Geometry(width,height,regions)
    }

    fun render(g:Geometry):JSONObject {
        val scale=minOf(1.0,480.0/maxOf(g.width,g.height))
        val width=(g.width*scale).roundToInt().coerceAtLeast(1)
        val height=(g.height*scale).roundToInt().coerceAtLeast(1)
        val pixels=ByteArray(width*height) { 18 }
        for(region in g.regions) {
            val l=(region.left*scale).roundToInt().coerceIn(0,width-1)
            val t=(region.top*scale).roundToInt().coerceIn(0,height-1)
            val r=(region.right*scale).roundToInt().coerceIn(l,width-1)
            val b=(region.bottom*scale).roundToInt().coerceIn(t,height-1)
            for(x in l..r) {pixels[t*width+x]=200.toByte();pixels[b*width+x]=200.toByte()}
            for(y in t..b) {pixels[y*width+l]=200.toByte();pixels[y*width+r]=200.toByte()}
        }
        val output=ByteArrayOutputStream()
        DataOutputStream(output).use { png ->
            png.writeLong(0x89504e470d0a1a0aUL.toLong())
            fun chunk(name:String,bytes:ByteArray) {
                val type=name.toByteArray(Charsets.US_ASCII)
                val crc=CRC32().apply {update(type);update(bytes)}
                png.writeInt(bytes.size);png.write(type);png.write(bytes);png.writeInt(crc.value.toInt())
            }
            val header=ByteArrayOutputStream()
            DataOutputStream(header).use { it.writeInt(width);it.writeInt(height);it.write(byteArrayOf(8,0,0,0,0)) }
            chunk("IHDR",header.toByteArray())
            val data=ByteArrayOutputStream()
            DeflaterOutputStream(data).use { compressed ->
                for(y in 0 until height) {compressed.write(0);compressed.write(pixels,y*width,width)}
            }
            chunk("IDAT",data.toByteArray())
            chunk("IEND",byteArrayOf())
        }
        return JSONObject().put("width",g.width).put("height",g.height)
            .put("imageWidth",width).put("imageHeight",height)
            .put("image","data:image/png;base64,"+Base64.getEncoder().encodeToString(output.toByteArray()))
    }

    /** Android must permit window capture. Its pixels are immediately recycled, never fed to render. */
    suspend fun platformAllowsWindow(service:AgentAccessibilityService, before:JSONObject):Boolean {
        if (android.os.Build.VERSION.SDK_INT<34 || !LocalScreenshot.eligible(before)) return false
        return try {
            val check=LocalScreenshot.windowCapture(service,before.getInt("windowId"))
            check.recycle()
            val latest=service.snapshot(includeRecentOcr=false)
            LocalScreenshot.eligible(latest) && ScopedAppImage.sameWindow(before,latest)
        } catch(e:CancellationException) {throw e}
        catch(_:Exception) {false}
    }
}
