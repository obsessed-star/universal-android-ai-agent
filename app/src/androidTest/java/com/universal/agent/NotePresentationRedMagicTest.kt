package com.universal.agent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.NoteCommand
import com.universal.agent.storage.OrbitNotesStore
import java.nio.file.Files
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotePresentationRedMagicTest {
    @Test fun findsExactPrivateNoteWithoutReadingItAloud(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-note-presentation")
        val dir=Files.createTempDirectory(i.targetContext.cacheDir.toPath(),"orbit-note-present-").toFile()
        val file=File(dir,"test.json")
        try{
            val store=OrbitNotesStore(file)
            assertEquals(OrbitNotesStore.Save.SAVED,store.add(NoteCommand.Draft("İş listesi","Türkçe not\nWi-Fi aç")))
            assertEquals(OrbitNotesStore.Save.SAVED,store.add(NoteCommand.Draft("İş listesi 2","Bu başka bir not.")))
            val before=file.readBytes()
            val variants=listOf("Zerage notunu büyük yazıyla göster: İŞ LİSTESİ","Zerage notunu sesli oku: iş listesi")
            for(input in variants){
                val request=NoteCommand.parse(input) as NoteCommand.Present
                assertEquals("Türkçe not\nWi-Fi aç",store.find(request.title)?.body)
            }
            assertNull(store.find("iş"))
            assertArrayEquals(before,file.readBytes())
        }finally{
            file.delete()
            File(dir,"test.json.new").delete()
            File(dir,"test.json.bak").delete()
            dir.delete()
        }
    }
}
