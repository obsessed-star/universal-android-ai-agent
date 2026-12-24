package com.universal.agent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.os.Bundle
import com.universal.agent.core.NoteCommand
import com.universal.agent.core.RemotePlan
import com.universal.agent.storage.OrbitNotesStore
import com.universal.agent.ui.TaskRouting
import java.nio.file.Files
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrbitNotesEngineRedMagicTest {
    @Test fun checksPersistenceInAnIsolatedTemporaryFolder(){
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-orbit-notes")
        val dir=Files.createTempDirectory(ctx.cacheDir.toPath(),"orbit-notes-test-").toFile()
        val file=File(dir,"test.json")
        var count=0
        fun prove(pass:Boolean){
            count++
            i.sendStatus(2,Bundle().apply{putString("noteCase",count.toString()+" pass="+pass)})
            assertTrue("case "+count,pass)
        }
        try{
            val store=OrbitNotesStore(file)
            val cmd="Zerage not kaydet: İŞ listesi | Süt\nEkmek | sonucu sesli oku"
            val draft=NoteCommand.parse(cmd) as NoteCommand.Draft
            prove(TaskRouting.choose(cmd,true,true,true,true)==TaskRouting.Route.NOTES && !RemotePlan.eligible(cmd))
            prove(store.titles().isEmpty() && !file.exists())
            prove(store.add(draft)==OrbitNotesStore.Save.SAVED)
            val reopened=OrbitNotesStore(file)
            prove(reopened.find("iş  listesi")?.body=="Süt\nEkmek | sonucu sesli oku")
            prove(reopened.add(NoteCommand.Draft("iş listesi","farklı"))==OrbitNotesStore.Save.EXISTS &&
                reopened.find("İŞ LİSTESİ")?.body==draft.body)
            prove(reopened.find("olmayan not")==null && reopened.titles()==listOf(draft.title))
            for(i in 1..39)assertEquals(OrbitNotesStore.Save.SAVED,reopened.add(NoteCommand.Draft("Başlık "+i,"test")))
            prove(reopened.add(NoteCommand.Draft("Fazla","test"))==OrbitNotesStore.Save.FULL && reopened.titles().size==40)
            file.writeText("sentetik bozuk kayıt")
            prove(runCatching{reopened.add(NoteCommand.Draft("Tekrar","test"))}.isFailure &&
                file.readText()=="sentetik bozuk kayıt")
        }finally{
            file.delete()
            File(dir,"test.json.new").delete()
            File(dir,"test.json.bak").delete()
            dir.delete()
        }
    }
}
