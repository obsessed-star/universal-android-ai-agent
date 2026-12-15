package com.universal.agent.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.universal.agent.core.NoteCommand
import com.universal.agent.storage.OrbitNotesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun OrbitNotesDialog(
    command:NoteCommand,store:OrbitNotesStore,
    onPresent:(OrbitNotesStore.Note,NoteCommand.Presentation)->Unit,
    onClose:()->Unit
){
    val scope=rememberCoroutineScope()
    var action by remember(command){mutableStateOf(command)}
    var feedback by remember(command){mutableStateOf<String?>(null)}
    var writing by remember(command){mutableStateOf(false)}
    val view by produceState<Any?>(null,action,store){
        val current=action
        value=null
        if(current is NoteCommand.Open || current is NoteCommand.Present || current is NoteCommand.Search || current==NoteCommand.ListNotes){
            value=withContext(Dispatchers.IO){
                runCatching{
                    when(current){
                        is NoteCommand.Open -> store.find(current.title) ?: "Bu başlıkta bir Orbit notu yok."
                        is NoteCommand.Present -> store.find(current.title) ?: "Bu başlıkta bir Orbit notu yok."
                        is NoteCommand.Search -> store.search(current.query)
                        else -> store.titles()
                    }
                }.getOrElse{"Orbit notları okunamadı. Hiçbir not değiştirilmedi."}
            }
        }
    }
    LaunchedEffect(action,view){
        val current=action as? NoteCommand.Present ?: return@LaunchedEffect
        val note=view as? OrbitNotesStore.Note ?: return@LaunchedEffect
        if(NoteCommand.storageKey(note.title)==NoteCommand.storageKey(current.title))
            onPresent(note,current.mode)
    }
    val isWrite=action is NoteCommand.Draft || action is NoteCommand.Append
    AlertDialog(onDismissRequest={if(!writing)onClose()},
        title={Text(when(action){
            is NoteCommand.Draft -> "Not taslağı"
            is NoteCommand.Append -> "Nota eklenecek metin"
            is NoteCommand.Open,is NoteCommand.Present -> "Orbit notu"
            is NoteCommand.Search -> "Not arama sonuçları"
            NoteCommand.ListNotes -> "Orbit notları"
            NoteCommand.Invalid -> "Not komutunu tamamla"
        })},
        text={
            Column(Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
                when(val current=action){
                    is NoteCommand.Draft -> {
                        Text(current.title)
                        SelectionContainer{Text(current.body)}
                        Text("Kaydet’e basarsan not yalnızca bu cihazda tutulur.")
                    }
                    is NoteCommand.Append -> {
                        Text(current.title); SelectionContainer{Text(current.body)}
                        Text("Ekle’ye basarsan bu metin mevcut notun sonuna eklenir.")
                    }
                    is NoteCommand.Present -> when(val resolved=view){
                        is String -> Text(resolved)
                        else -> Text("Not açılıyor…")
                    }
                    is NoteCommand.Open -> when(val resolved=view){
                        is OrbitNotesStore.Note -> {
                            Text(resolved.title)
                            SelectionContainer{Text(resolved.body)}
                            Row {
                                TextButton(onClick={onPresent(resolved,NoteCommand.Presentation.LARGE)}){Text("Büyük göster")}
                                TextButton(onClick={onPresent(resolved,NoteCommand.Presentation.SPEECH)}){Text("Sesli okuma")}
                            }
                        }
                        is String -> Text(resolved)
                        else -> Text("Not açılıyor…")
                    }
                    NoteCommand.ListNotes,is NoteCommand.Search -> when(val resolved=view){
                        is List<*> -> {
                            if(resolved.isEmpty()) Text(if(current is NoteCommand.Search)
                                "Aramana uyan not yok." else "Henüz kayıtlı Orbit notun yok.")
                            resolved.filterIsInstance<String>().forEach{title->
                                TextButton(onClick={action=NoteCommand.Open(title)}){Text(title)}
                            }
                        }
                        is String -> Text(resolved)
                        else -> Text("Not başlıkları açılıyor…")
                    }
                    NoteCommand.Invalid -> Text("Örnek: Orbit notlarında ara: süt. Eklemek için: Orbit notuna ekle: Alışveriş | Yoğurt")
                }
                feedback?.let{Text(it)}
            }
        },
        confirmButton={
            val current=action
            if(isWrite && feedback==null){
                TextButton(enabled=!writing,onClick={
                    writing=true
                    scope.launch{
                        feedback=withContext(Dispatchers.IO){
                            runCatching {
                                when(current){
                                    is NoteCommand.Draft -> when(store.add(current)){
                                        OrbitNotesStore.Save.SAVED -> "Not kaydedildi."
                                        OrbitNotesStore.Save.EXISTS -> "Bu başlık daha önce kullanılmış. Mevcut not değiştirilmedi."
                                        OrbitNotesStore.Save.FULL -> "Orbit not defteri dolu. Mevcut notlar değiştirilmedi."
                                    }
                                    is NoteCommand.Append -> when(store.append(current)){
                                        OrbitNotesStore.AppendResult.APPENDED -> "Metin notun sonuna eklendi."
                                        OrbitNotesStore.AppendResult.MISSING -> "Bu başlıkta bir not yok. Yeni not oluşturulmadı."
                                        OrbitNotesStore.AppendResult.TOO_LONG -> "Notun sınırı 1.200 karakter. Mevcut not değiştirilmedi."
                                        OrbitNotesStore.AppendResult.REPEATED -> "Bu metin zaten notun sonunda."
                                    }
                                    else -> "Not değiştirilmedi."
                                }
                            }.getOrElse{"Not değişikliği doğrulanamadı."}
                        }
                        writing=false
                    }
                }){Text(if(writing)"Kaydediliyor…" else if(current is NoteCommand.Append)"Ekle" else "Kaydet")}
            }else TextButton(onClick=onClose){Text("Kapat")}
        },
        dismissButton={if(isWrite && feedback==null)TextButton(enabled=!writing,onClick=onClose){Text("Vazgeç")}}
    )
}
