package com.universal.agent.core

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import java.io.InputStream
import java.util.Locale

/** Read-only, bounded byte comparison of two explicitly selected documents. */
internal object FileCompare {
    enum class Result { IDENTICAL, DIFFERENT, SAME_SELECTION, TOO_LARGE, UNREADABLE }
    private const val limit=16*1024*1024
    private val forms=listOf(
        Regex("""(?:iki |bu iki |sectigim iki )?(?:dosya|dosyayi|dosyalari) (?:karsilastir|ayni mi|ayni dosya mi|birebir ayni mi)"""),
        Regex("""(?:(?:bu )?iki dosyanin )?(?:icerigi|icerikleri) (?:ayni mi|birebir ayni mi)"""),
        Regex("""biri digerinin kopyasi mi"""),
        Regex("""(?:ayni|kopya) dosya kontrolu""")
    )
    fun matches(s:String):Boolean {
        if(s.length>100 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val line=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr")))
            .replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")
            .replace("dosayayi","dosyayi").replace("karsilastirir misin","karsilastir")
        return forms.any{it.matches(line)}
    }
    fun picker():Intent=Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true).apply {
            if(Build.VERSION.SDK_INT>=26)putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                DocumentsContract.buildDocumentUri("com.android.providers.downloads.documents","downloads"))
        }
    fun read(r:ContentResolver,a:Uri,b:Uri):Result {
        if(a.scheme!="content" || b.scheme!="content")return Result.UNREADABLE
        if(SelectedDocument.same(a,b))return Result.SAME_SELECTION
        return try {
            r.openInputStream(a)?.use{left->r.openInputStream(b)?.use{right->compare(left,right)}}
                ?:Result.UNREADABLE
        }catch(_:java.io.IOException){Result.UNREADABLE}
        catch(_:SecurityException){Result.UNREADABLE}
        catch(_:IllegalArgumentException){Result.UNREADABLE}
    }
    internal fun compare(a:InputStream,b:InputStream,maxBytes:Int=limit):Result {
        require(maxBytes in 1..limit)
        val first=ByteArray(8192)
        val second=ByteArray(8192)
        var count=0
        while(true){
            val want=minOf(first.size,maxBytes-count+1)
            val x=block(a,first,want)
            val y=block(b,second,want)
            if(count+maxOf(x,y)>maxBytes)return Result.TOO_LARGE
            if(x!=y)return Result.DIFFERENT
            for(i in 0 until x)if(first[i]!=second[i])return Result.DIFFERENT
            if(x<want)return Result.IDENTICAL
            count+=x
        }
    }
    private fun block(source:InputStream,bytes:ByteArray,want:Int):Int{
        var at=0
        while(at<want){
            val n=source.read(bytes,at,want-at)
            if(n<0)break
            if(n==0){val v=source.read();if(v<0)break;bytes[at++]=v.toByte()}
            else at+=n
        }
        return at
    }
}