package com.universal.agent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.os.Bundle
import com.universal.agent.core.NoteCommand
import com.universal.agent.storage.OrbitNotesStore
import java.nio.file.Files
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NoteSearchAppendEngineRedMagicTest {
    @Test fun relaunchPreservesBodyAndSearchDoesNotModifyFile(){
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-note-search")
        val dir=Files.createTempDirectory(ctx.cacheDir.toPath(),"orbit-note-search-").toFile()
        val file=File(dir,"test.json")
        var count=0
        fun prove(pass:Boolean){
            count++
            i.sendStatus(2,Bundle().apply{putString("noteExtensionCase",count.toString()+" pass="+pass)})
            assertTrue("case "+count,pass)
        }
        try{
            val notes=OrbitNotesStore(file)
            assertEquals(OrbitNotesStore.Save.SAVED,notes.add(NoteCommand.Draft("Alışveriş","Süt\nEkmek")))
            assertEquals(OrbitNotesStore.Save.SAVED,notes.add(NoteCommand.Draft("Ders","Soğuk süt örneği")))
            assertEquals(OrbitNotesStore.Save.SAVED,notes.add(NoteCommand.Draft("Dolu","x".repeat(1200))))
            val before=file.readBytes()
            prove(notes.search("sUt")==listOf("Ders","Alışveriş"))
            prove(notes.search("alisveris SÜT")==listOf("Alışveriş"))
            prove(notes.search("soGuk süt")==listOf("Ders"))
            prove(notes.search("süt balık").isEmpty() && before.contentEquals(file.readBytes()))
            val addition=NoteCommand.parse("Zerage notuna ekle: alışveriş | Yoğurt") as NoteCommand.Append
            prove(notes.append(addition)==OrbitNotesStore.AppendResult.APPENDED)
            val reopened=OrbitNotesStore(file)
            prove(reopened.find("Alışveriş")?.body=="Süt\nEkmek\nYoğurt" && reopened.search("YOĞURT")==listOf("Alışveriş"))
            val saved=file.readBytes()
            prove(reopened.append(addition)==OrbitNotesStore.AppendResult.REPEATED &&
                reopened.append(NoteCommand.Append("Olmayan","Yoğurt"))==OrbitNotesStore.AppendResult.MISSING)
            prove(reopened.append(NoteCommand.Append("Dolu","Yoğurt"))==OrbitNotesStore.AppendResult.TOO_LONG &&
                saved.contentEquals(file.readBytes()))
        }finally{
            file.delete()
            File(dir,"test.json.new").delete()
            File(dir,"test.json.bak").delete()
            dir.delete()
        }
    }
}
