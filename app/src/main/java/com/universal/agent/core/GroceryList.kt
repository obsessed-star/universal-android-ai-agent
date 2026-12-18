package com.universal.agent.core
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** A device-only checklist. An item is never purchased, sent or removed. */
internal object GroceryList {
    data class Item(val title:String,val done:Boolean=false)
    sealed interface Request{
        data object Open:Request
        data class Add(val names:List<String>):Request
    }
    private val tr=Locale.forLanguageTag("tr")
    private const val MAX=60
    private const val STORE="orbit_grocery"
    private const val KEY="items_v1"
    private const val list="""(?:alisveris|market) liste"""
    private val show=Regex("""(?:$list(?:mi|sini) (?:goster|ac)|$list(?:m|si)?(?: nerede)?|marketten ne alacagim|alisveris listemde ne var|market listemde ne var|(?:alisveris|market) listemde ne kaldi)""")
    private val prefix=Regex("""$list(?:me|sine|sini yap):? ?(.+?)(?: ekle(?:r misin)?| ekleyebilir misin)?""")
    private val addEnding=Regex(""" (?:ekle(?:r misin)?|ekleyebilir misin)$""")
    private val split=Regex("""[,;]|\s+(?:[vV][eE])\s+""")
    private val item=Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N} .,'’()&%+\-]{0,64}""")
    private fun key(s:String)=LocalSpelling.fold(s.lowercase(tr))
    private fun normalize(s:String):String?{
        if(s.length>330||s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return null
        var q=Normalizer.normalize(s.trim(),Normalizer.Form.NFC).replace(Regex(" +")," ").trimEnd('!','?','.').trimEnd()
        if(key(q).startsWith("lutfen "))q=q.drop(7)
        if(key(q).endsWith(" lutfen"))q=q.dropLast(7)
        return q
    }
    fun isRequest(s:String):Boolean {
        val q=normalize(s)?.let(::key)?:return false
        return show.matches(q)||(prefix.matches(q)&&(q.contains(":")||addEnding.containsMatchIn(q)||q.contains(" listesini yap ")))
    }
    fun parse(s:String):Request?{
        val raw=normalize(s)?:return null
        val q=key(raw)
        if(q.length!=raw.length)return null
        if(show.matches(q))return Request.Open
        if(!isRequest(s))return null
        val hit=prefix.matchEntire(q)?.groups?.get(1)?:return null
        val body=raw.substring(hit.range).trim()
        if(key(body).contains(Regex("""\b(?:sil|gonder|paylas|siparis|satin al|sonra|temizle)\b""")))return null
        val names=body.split(split).map{it.trim()}.filter{it.isNotEmpty()}
        if(names.size !in 1..12||names.any{!item.matches(it)||!it.any(Char::isLetter)})return null
        return Request.Add(names.distinctBy(::key))
    }
    internal fun merge(current:List<Item>,names:List<String>):List<Item>?{
        val result=(current+names.map{Item(it)}).distinctBy{key(it.title)}
        return result.takeIf{it.size<=MAX}
    }
    private fun prefs(c:Context)=c.getSharedPreferences(STORE,Context.MODE_PRIVATE)
    @Synchronized fun load(c:Context):List<Item>? = runCatching{
        val raw=prefs(c).getString(KEY,"[]") ?: return null
        val data=JSONArray(raw)
        require(data.length()<=MAX)
        List(data.length()){i->
            val row=data.getJSONObject(i)
            val title=row.getString("title")
            require(item.matches(title))
            Item(title,row.getBoolean("done"))
        }.also{require(it.distinctBy{x->key(x.title)}.size==it.size)}
    }.getOrNull()
    private fun write(c:Context,rows:List<Item>):List<Item>?{
        val json=JSONArray()
        rows.forEach{json.put(JSONObject().put("title",it.title).put("done",it.done))}
        return rows.takeIf{prefs(c).edit().putString(KEY,json.toString()).commit()}
    }
    @Synchronized fun add(c:Context,names:List<String>):List<Item>?=runCatching{
        val current=load(c)?:return null
        val added=merge(current,names)?:return null
        if(current==added)current else write(c,added)
    }.getOrNull()
    @Synchronized fun check(c:Context,title:String,done:Boolean):List<Item>?=runCatching{
        val current=load(c)?:return null
        if(current.none{it.title==title})return null
        write(c,current.map{if(it.title==title)it.copy(done=done) else it})
    }.getOrNull()
}