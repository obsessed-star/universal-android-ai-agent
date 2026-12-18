package com.universal.agent.core

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import java.util.Locale

/** Reports the selected soft keyboard without requesting input, reading keystrokes or changing it. */
internal object CurrentKeyboard {
    private val variants=listOf(
        Regex("""(?:su an |simdi |telefonumda |telefonda )?hangi klavye(?:yi)? (?:secili|acik|aktif|kullaniyorum|kullaniyor|kullaniliyor|devrede)"""),
        Regex("""(?:su anki |secili |aktif |varsayilan |mevcut )?klavye(?:m|nin adi| adi)? (?:ne|nedir|hangisi|adini goster)"""),
        Regex("""(?:secili|aktif|varsayilan|mevcut) klavyeyi (?:goster|soyle)"""),
        Regex("""su an hangi klavye var""")
    )
    private val english=Regex("""(?:which keyboard (?:am i using|is (?:active|selected))|what(?: is|['’]s) (?:my|the) (?:current|default) keyboard|(?:show|tell) me (?:my|the) (?:current|default) keyboard)""")
    fun matches(s:String):Boolean {
        if(s.length>105 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val line=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr")))
            .replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen")
            .replace("klvaye","klavye").replace("klavyee","klavye")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
        return variants.any{it.matches(line)} || english.matches(en)
    }
    internal fun cleanLabel(s:String?):String?=s?.take(110)?.filterNot{
        it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()
    }?.trim()?.takeIf{it.isNotEmpty()}
    internal fun <T> selectedLegacy(id:String?,enabled:List<T>,key:(T)->String):T? =
        id?.takeIf{it.isNotBlank()}?.let{selected->enabled.singleOrNull{key(it)==selected}}
    fun read(c:Context):String?=runCatching{
        val input=c.getSystemService(InputMethodManager::class.java) ?: return null
        val info=if(Build.VERSION.SDK_INT>=34)input.currentInputMethodInfo else {
            val id=Settings.Secure.getString(c.contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)
            selectedLegacy(id,input.enabledInputMethodList){it.id}
        }
        cleanLabel(info?.loadLabel(c.packageManager)?.toString())
    }.getOrNull()
}