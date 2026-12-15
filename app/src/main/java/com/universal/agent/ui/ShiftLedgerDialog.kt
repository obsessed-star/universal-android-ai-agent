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
            if(rows==null)note="Vardiya defteri okunamadı."
        }
    }
    val pending=remove
    if(pending!=null){
        AlertDialog(onDismissRequest={if(!busy)remove=null},title={Text("Vardiyayı sil?")},text={Text(pending.label())},
            confirmButton={TextButton(enabled=!busy,onClick={
                busy=true
                scope.launch{
                    val outcome=withContext(Dispatchers.IO){ShiftLedger.delete(app,pending)}
                    if(outcome==ShiftLedger.Result.DELETED)rows=rows?.filter{it!=pending}
                    else note="Vardiya silinemedi."
                    remove=null;busy=false
                }
            }){Text("Kaydı sil")}},
            dismissButton={TextButton(enabled=!busy,onClick={remove=null}){Text("Vazgeç")}})
    }else if(note!=null){
        AlertDialog(onDismissRequest=close,title={Text("Vardiya defteri")},text={Text(note.orEmpty())},
            confirmButton={TextButton(onClick=close){Text("Kapat")}})
    }else when(command){
        is ShiftLedger.Command.Add->AlertDialog(
            onDismissRequest={if(!busy)close()},title={Text("Vardiya önizlemesi")},text={Text(command.entry.label())},
            confirmButton={TextButton(enabled=!busy,onClick={
                busy=true
                scope.launch{
                    val outcome=withContext(Dispatchers.IO){ShiftLedger.add(app,command.entry)}
                    note=when(outcome){
                        ShiftLedger.Result.SAVED->"Vardiya kaydedildi."
                        ShiftLedger.Result.EXISTS->"Bu vardiya zaten kayıtlı."
                        ShiftLedger.Result.OVERLAP->"Bu vardiya başka bir kayıtla çakışıyor."
                        ShiftLedger.Result.FULL->"Vardiya defteri dolu. Yeni kayıt için bir kayıt sil."
                        else->"Vardiya kaydedilemedi."
                    }
                    busy=false
                }
            }){Text("Vardiyayı kaydet")}},
            dismissButton={TextButton(enabled=!busy,onClick=close){Text("Vazgeç")}})
        is ShiftLedger.Command.Month->AlertDialog(
            onDismissRequest=close,title={Text("Vardiya defteri")},text={Column{
                Text(command.month.toString())
                val all=rows
                if(all==null)Text("Kayıtlar yükleniyor…") else {
                    Text("Toplam net: "+ShiftHours.shown(all.sumOf{it.net}))
                    Text("Gece vardiyası, başladığı aya yazılır.")
                    if(all.isEmpty())Text("Bu ay kayıt yok.")
                    else LazyColumn(Modifier.heightIn(max=260.dp)){
                        items(all,key={it.line()}){row->
                            Column{Text(row.label());TextButton(onClick={remove=row}){Text("Kaydı kaldır")}}
                        }
                    }
                }
            }},
            confirmButton={TextButton(onClick=close){Text("Kapat")}})
        null->AlertDialog(onDismissRequest=close,title={Text("Vardiya defteri")},text={
            Text("Örnek: Vardiya kaydı: 2026-12-15 18:00-02:00, 30 dakika mola")
        },confirmButton={TextButton(onClick=close){Text("Kapat")}})
    }
}