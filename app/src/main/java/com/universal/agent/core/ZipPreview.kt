package com.universal.agent.core
import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Metadata first. Never writes archive entry paths, only a single explicit document destination. */
internal object ZipPreview {
    private const val ARCHIVE=20*1024*1024
    private const val ENTRY=6*1024*1024
    data class Item(val path:String,val name:String,val bytes:Long,val crc:Long){
        val canExtract get()=bytes in 0..ENTRY.toLong()&&crc>=0
    }
    data class Opened(val data:ByteArray,val items:List<Item>,val count:Int,val ignored:Int)
    private val forms=listOf(
        Regex("""(?:bu )?zip(?: dosyasinin| arsivinin|'in|in)? icinde ne var"""),
        Regex("""(?:bu )?zip(?: dosyasinin| arsivinin|'in|in) icerigini (?:goster|listele|onizle)"""),
        Regex("""(?:bu )?zip(?: dosyasini| arsivini) (?:incele|onizle)"""),
        Regex("""zip(?:'teki|teki| icindeki| arsivindeki) dosyalari (?:goster|listele)""")
    )
    private val english=Regex("""(?:what(?: is|['’]s) (?:inside|in) (?:this |the )?zip(?: file| archive)?|(?:list|preview|show) (?:the )?(?:files|contents) (?:inside|in|of) (?:this |the )?zip(?: file| archive)?)""")
    fun matches(s:String):Boolean{
        if(s.length>125||s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return false
        val q=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr")))
            .replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
            .replace("icergini","icerigini")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("please ").removeSuffix(" please")
        return forms.any{it.matches(q)} || english.matches(en)
    }
    internal fun safeName(path:String):String?{
        if(path.isBlank()||path.length>300||path.startsWith("/")||
           path.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()||it in "\\:*?\"<>|"})return null
        val parts=path.split('/')
        if(parts.size>14||parts.any{it.isBlank()||it=="."||it==".."||it.length>125||it.last() in " ."})return null
        val name=parts.last()
        if(name.startsWith('.')||name.substringBefore('.').uppercase(Locale.ROOT).matches(Regex("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]")))return null
        return name
    }
    private fun bounded(stream:InputStream,max:Int):ByteArray?{
        val result=ByteArrayOutputStream(4096)
        val b=ByteArray(32768)
        while(true){
            val n=stream.read(b)
            if(n<0)return result.toByteArray()
            if(n==0||result.size()+n>max)return null
            result.write(b,0,n)
        }
    }
    private inline fun <T> openZip(cache:File,bytes:ByteArray,read:(ZipFile)->T):T?{
        if(bytes.size !in 22..ARCHIVE)return null
        try{
            val f=File.createTempFile("orbit-archive-", ".zip",cache)
            try{f.writeBytes(bytes);return ZipFile(f).use(read)}
            finally{f.delete()}
        }catch(_:Exception){return null}
    }
    fun inspect(cache:File,r:ContentResolver,uri:Uri):Opened?{
        if(uri.scheme!="content")return null
        val data=try{r.openInputStream(uri)?.use{bounded(it,ARCHIVE)}}catch(_:Exception){null}?:return null
        return openZip(cache,data){z->
            require(z.size()<=1000)
            val entries=z.entries().toList().filterNot(ZipEntry::isDirectory)
            val duplicates=entries.groupingBy{it.name}.eachCount()
            val ok=entries.mapNotNull{e->
                safeName(e.name)?.takeIf{duplicates[e.name]==1}?.let{Item(e.name,it,e.size,e.crc)}
            }
            Opened(data,ok.take(50),entries.size,entries.size-ok.size)
        }
    }
    fun extract(cache:File,z:Opened,item:Item):ByteArray?{
        if(!item.canExtract||item !in z.items)return null
        return openZip(cache,z.data){file->
            val e=file.getEntry(item.path)?:return null
            if(e.isDirectory||e.size!=item.bytes||e.crc!=item.crc)return null
            val b=file.getInputStream(e)?.use{bounded(it,ENTRY)}?:return null
            if(b.size.toLong()!=item.bytes||CRC32().apply{update(b)}.value!=item.crc)return null
            b
        }
    }
}