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
                        is NoteCommand.Open -> store.find(current.title) ?: "No Zerage note has this title."
                        is NoteCommand.Present -> store.find(current.title) ?: "No Zerage note has this title."
                        is NoteCommand.Search -> store.search(current.query)
                        else -> store.titles()
                    }
                }.getOrElse{"Could not read Zerage notes. No notes changed."}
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
            is NoteCommand.Draft -> "Draft note"
            is NoteCommand.Append -> "Append to note"
            is NoteCommand.Open,is NoteCommand.Present -> "Zerage note"
            is NoteCommand.Search -> "Note search results"
            NoteCommand.ListNotes -> "Zerage notes"
            NoteCommand.Invalid -> "Complete your note command"
        })},
        text={
            Column(Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
                when(val current=action){
                    is NoteCommand.Draft -> {
                        Text(current.title)
                        SelectionContainer{Text(current.body)}
                        Text("Tap Save to keep this note on this device only.")
                    }
                    is NoteCommand.Append -> {
                        Text(current.title); SelectionContainer{Text(current.body)}
                        Text("Tap Append to add this text to the end of your note.")
                    }
                    is NoteCommand.Present -> when(val resolved=view){
                        is String -> Text(resolved)
                        else -> Text("Opening note…")
                    }
                    is NoteCommand.Open -> when(val resolved=view){
                        is OrbitNotesStore.Note -> {
                            Text(resolved.title)
                            SelectionContainer{Text(resolved.body)}
                            Row {
                                TextButton(onClick={onPresent(resolved,NoteCommand.Presentation.LARGE)}){Text("Large print")}
                                TextButton(onClick={onPresent(resolved,NoteCommand.Presentation.SPEECH)}){Text("Read aloud")}
                            }
                        }
                        is String -> Text(resolved)
                        else -> Text("Opening note…")
                    }
                    NoteCommand.ListNotes,is NoteCommand.Search -> when(val resolved=view){
                        is List<*> -> {
                            if(resolved.isEmpty()) Text(if(current is NoteCommand.Search)
                                "No notes match your search." else "You have no saved notes yet.")
                            resolved.filterIsInstance<String>().forEach{title->
                                TextButton(onClick={action=NoteCommand.Open(title)}){Text(title)}
                            }
                        }
                        is String -> Text(resolved)
                        else -> Text("Loading notes…")
                    }
                    NoteCommand.Invalid -> Text("Try “Search Zerage notes: milk” or “Append to Zerage note: Shopping | Yogurt”.")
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
                                        OrbitNotesStore.Save.SAVED -> "Note saved."
                                        OrbitNotesStore.Save.EXISTS -> "A note with this title already exists. It was left unchanged."
                                        OrbitNotesStore.Save.FULL -> "Your notebook is full. No notes changed."
                                    }
                                    is NoteCommand.Append -> when(store.append(current)){
                                        OrbitNotesStore.AppendResult.APPENDED -> "Text added to the end of the note."
                                        OrbitNotesStore.AppendResult.MISSING -> "No note has this title. No new note was created."
                                        OrbitNotesStore.AppendResult.TOO_LONG -> "Notes can have up to 1,200 characters. Your note was left unchanged."
                                        OrbitNotesStore.AppendResult.REPEATED -> "Your note already ends with this text."
                                    }
                                    else -> "Your note was left unchanged."
                                }
                            }.getOrElse{"Could not verify the change to your note."}
                        }
                        writing=false
                    }
                }){Text(if(writing)"Saving…" else if(current is NoteCommand.Append)"Append" else "Save")}
            }else TextButton(onClick=onClose){Text("Close")}
        },
        dismissButton={if(isWrite && feedback==null)TextButton(enabled=!writing,onClick=onClose){Text("Cancel")}}
    )
}
