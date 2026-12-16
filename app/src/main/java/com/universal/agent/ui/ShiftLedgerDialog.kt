package com.universal.agent.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universal.agent.core.ShiftHours
import com.universal.agent.core.ShiftLedger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ShiftLedgerDialog(input:String?,close:()->Unit){
    if(input==null)return
    val app=LocalContext.current.applicationContext
    val command=remember(input){ShiftLedger.parse(input)}
    var note by remember(input){mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var remove by remember{mutableStateOf<ShiftLedger.Entry?>(null)}
    var rows by remember(input){mutableStateOf<List<ShiftLedger.Entry>?>(null)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(command){
        if(command is ShiftLedger.Command.Month){
            rows=withContext(Dispatchers.IO){ShiftLedger.month(app,command.month)}
            if(rows==null)note="Could not read your shift log."
        }
    }
    val pending=remove
    if(pending!=null){
        AlertDialog(onDismissRequest={if(!busy)remove=null},title={Text("Delete this shift?")},text={Text(pending.label())},
            confirmButton={TextButton(enabled=!busy,onClick={
                busy=true
                scope.launch{
                    val outcome=withContext(Dispatchers.IO){ShiftLedger.delete(app,pending)}
                    if(outcome==ShiftLedger.Result.DELETED)rows=rows?.filter{it!=pending}
                    else note="Could not delete this shift."
                    remove=null;busy=false
                }
            }){Text("Delete shift")}},
            dismissButton={TextButton(enabled=!busy,onClick={remove=null}){Text("Cancel")}})
    }else if(note!=null){
        AlertDialog(onDismissRequest=close,title={Text("Shift log")},text={Text(note.orEmpty())},
            confirmButton={TextButton(onClick=close){Text("Close")}})
    }else when(command){
        is ShiftLedger.Command.Add->AlertDialog(
            onDismissRequest={if(!busy)close()},title={Text("Shift preview")},text={Text(command.entry.label())},
            confirmButton={TextButton(enabled=!busy,onClick={
                busy=true
                scope.launch{
                    val outcome=withContext(Dispatchers.IO){ShiftLedger.add(app,command.entry)}
                    note=when(outcome){
                        ShiftLedger.Result.SAVED->"Shift saved."
                        ShiftLedger.Result.EXISTS->"This shift is already in your log."
                        ShiftLedger.Result.OVERLAP->"This shift overlaps with another entry."
                        ShiftLedger.Result.FULL->"Your shift log is full. Delete an entry to make room."
                        else->"Could not save your shift."
                    }
                    busy=false
                }
            }){Text("Save shift")}},
            dismissButton={TextButton(enabled=!busy,onClick=close){Text("Cancel")}})
        is ShiftLedger.Command.Month->AlertDialog(
            onDismissRequest=close,title={Text("Shift log")},text={Column{
                Text(command.month.toString())
                val all=rows
                if(all==null)Text("Loading shifts…") else {
                    Text("Net hours: "+ShiftHours.shown(all.sumOf{it.net}))
                    Text("Overnight shifts count toward the month they start in.")
                    if(all.isEmpty())Text("No shifts recorded this month.")
                    else LazyColumn(Modifier.heightIn(max=260.dp)){
                        items(all,key={it.line()}){row->
                            Column{Text(row.label());TextButton(onClick={remove=row}){Text("Remove shift")}}
                        }
                    }
                }
            }},
            confirmButton={TextButton(onClick=close){Text("Close")}})
        null->AlertDialog(onDismissRequest=close,title={Text("Shift log")},text={
            Text("Try “Log shift: 2026-12-15 18:00-02:00, 30 minute break”.")
        },confirmButton={TextButton(onClick=close){Text("Close")}})
    }
}