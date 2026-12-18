package com.universal.agent.core

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.util.Locale

/** Starts a user-controlled picker; does not enumerate files or open any stream. */
internal object DownloadFinder {
    enum class Kind(val title:String,val mime:String){
        PDF("Downloaded PDFs","application/pdf"),
        ALL("Downloaded files","*/*")
    }
    private val tr=Locale.forLanguageTag("tr")
    private val pdf=Regex("""(?:indirdigim|indirilen|telefona indirdigim) pdf(?:'?(?:yi|i|ler|leri))? (?:nerede|nereden bulurum|nereden acarim|bul|goster)|indirilenlerdeki pdf(?:'?(?:yi|i|leri)) (?:bul|goster)""")
    private val all=Regex("""(?:indirdigim dosya(?:yi|lar|lari)?|indirilen(?: dosyalar(?:i)?| belgeler(?:i)?)|telefona indirdigim dosya) (?:nerede|nereden bulurum|nereye gitti|bul|goster|klasorunu ac|ekranini ac|ac)|indirilenler(?:i| klasorunu) (?:ac|goster)|indirilenler nerede""")
    private val englishPdf=Regex("""(?:where (?:is|are|can i find) (?:the |my )?(?:pdfs? i downloaded|downloaded pdfs?)|(?:find|show(?: me)?) (?:the |my )?downloaded pdfs?|where did (?:the |my )?pdfs? i (?:just )?downloaded go)""")
    private val englishAll=Regex("""(?:where (?:are|can i find) (?:the |my )?downloads|open (?:the |my )?downloads(?: folder)?|(?:show(?: me)?|find) (?:the |my )?downloaded files|where did (?:the |my )?files? i (?:just )?downloaded go)""")
    fun parse(s:String):Kind? {
        if(s.length>140 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("please ").removeSuffix(" please")
        return when{
            pdf.matches(v) || englishPdf.matches(en) -> Kind.PDF
            all.matches(v) || englishAll.matches(en) -> Kind.ALL
            else->null
        }
    }
    private const val downloads="com.android.providers.downloads.documents"
    private val localProviders=setOf(downloads,"com.android.externalstorage.documents","com.android.providers.media.documents")
    fun picker(pm:PackageManager,kind:Kind):Intent? {
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(kind.mime)
            .putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            .putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUri(downloads,"downloads"))
        val target=pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY)
            ?.activityInfo?.takeIf{it.exported && it.permission.isNullOrEmpty()} ?: return null
        return intent.setComponent(ComponentName(target.packageName,target.name))
    }
    fun name(resolver:ContentResolver,uri:Uri,kind:Kind):String? {
        if(uri.scheme!="content" || uri.authority !in localProviders)return null
        return runCatching {
            if(kind==Kind.PDF && resolver.getType(uri)!="application/pdf")return null
            resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{cursor->
                val column=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if(column<0 || !cursor.moveToFirst())null else cleanName(cursor.getString(column))
            }
        }.getOrNull()
    }
    internal fun cleanName(raw:String?):String? = raw?.take(200)?.filterNot{
        it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()
    }?.trim()?.takeIf{it.isNotEmpty()}
}
