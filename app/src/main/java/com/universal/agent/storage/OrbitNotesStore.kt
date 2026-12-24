package com.universal.agent.storage

import android.util.AtomicFile
import com.universal.agent.core.NoteCommand
import com.universal.agent.core.LocalSpelling
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException

/** Kept in Zerage's no-backup private directory; never in task history or cloud requests. */
internal class OrbitNotesStore(file:File) {
    data class Note(val title:String,val body:String)
    enum class Save { SAVED, EXISTS, FULL }
    enum class AppendResult { APPENDED, MISSING, TOO_LONG, REPEATED }
    private val atomic=AtomicFile(file)
    private companion object { val lock=Any() }

    private fun load():List<Note> {
        val payload=try{atomic.readFully()}catch(e:FileNotFoundException){
            if(atomic.baseFile.exists())throw e
            return emptyList()
        }
        check(payload.size<=300_000)
        val json=JSONArray(payload.toString(Charsets.UTF_8))
        check(json.length()<=40)
        return (0 until json.length()).map{idx->
            val item=json.getJSONObject(idx)
            Note(item.getString("title"),item.getString("body"))
        }
    }

    fun titles():List<String> = synchronized(lock){load().asReversed().map{it.title}}
    fun find(title:String):Note? = synchronized(lock){
        val key=NoteCommand.storageKey(title)
        load().singleOrNull{NoteCommand.storageKey(it.title)==key}
    }
    fun search(query:String):List<String> = synchronized(lock){
        fun searchable(text:String)=LocalSpelling.fold(NoteCommand.storageKey(text)).replace(Regex("""\s+""")," ")
        val terms=searchable(query).split(" ").filter(String::isNotBlank)
        if(terms.isEmpty())return@synchronized emptyList()
        load().asReversed().filter{
            val words=searchable(it.title+"\n"+it.body)
            terms.all(words::contains)
        }.map{it.title}
    }

    fun append(draft:NoteCommand.Append):AppendResult = synchronized(lock){
        require(draft.title.isNotBlank() && draft.title.length<=60 && draft.body.isNotBlank() && draft.body.length<=1200)
        val notes=load()
        val key=NoteCommand.storageKey(draft.title)
        val index=notes.indexOfFirst{NoteCommand.storageKey(it.title)==key}
        if(index<0)return@synchronized AppendResult.MISSING
        val old=notes[index]
        if(old.body==draft.body || old.body.endsWith("\n"+draft.body))return@synchronized AppendResult.REPEATED
        val body=old.body+"\n"+draft.body
        if(body.length>1200)return@synchronized AppendResult.TOO_LONG
        val updated=notes.toMutableList().apply{set(index,Note(old.title,body))}
        write(updated)
        if(find(draft.title)?.body!=body)throw java.io.IOException("Append could not be verified")
        AppendResult.APPENDED
    }

    fun add(draft:NoteCommand.Draft):Save = synchronized(lock){
        require(draft.title.isNotBlank() && draft.title.length<=60 && draft.body.isNotBlank() && draft.body.length<=1200)
        val notes=load()
        val key=NoteCommand.storageKey(draft.title)
        if(notes.any{NoteCommand.storageKey(it.title)==key})return@synchronized Save.EXISTS
        if(notes.size>=40)return@synchronized Save.FULL
        write(notes+Note(draft.title,draft.body))
        if(find(draft.title)?.body!=draft.body)throw java.io.IOException("Note write could not be verified")
        Save.SAVED
    }

    private fun write(notes:List<Note>){
        val data=JSONArray()
        notes.forEach{
            data.put(JSONObject().put("title",it.title).put("body",it.body))
        }
        val out=atomic.startWrite()
        try{
            out.write(data.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(out)
        }catch(e:Exception){atomic.failWrite(out);throw e}
    }
}
