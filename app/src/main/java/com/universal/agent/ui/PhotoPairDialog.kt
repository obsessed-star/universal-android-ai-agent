package com.universal.agent.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universal.agent.core.PhotoCopy
import com.universal.agent.core.PhotoPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PhotoPairDialog(layout:PhotoPair.Layout?,close:()->Unit){
    val resolver=LocalContext.current.contentResolver
    val scope=rememberCoroutineScope()
    var first by rememberSaveable(layout){mutableStateOf<Uri?>(null)}
    var second by rememberSaveable(layout){mutableStateOf<Uri?>(null)}
    var preview by remember(layout){mutableStateOf<PhotoPair.Copy?>(null)}
    var message by remember(layout){mutableStateOf<String?>(null)}
    var busy by remember(layout){mutableStateOf(false)}
    val open=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(layout!=null){
            val a=first
            when{
                uri==null->{message="Fotoğraf seçimi iptal edildi.";busy=false}
                a==null->{first=uri;busy=false}
                PhotoPair.same(a,uri)->{message="Aynı dosya iki kez seçildi. İki farklı fotoğraf seç.";busy=false}
                else->{
                    second=uri
                    scope.launch{
                        val result=withContext(Dispatchers.IO){PhotoPair.create(resolver,a,uri,layout)}
                        when(result){
                            is PhotoPair.Result.Ready->preview=result.copy
                            PhotoPair.Result.Duplicate->message="Aynı dosya iki kez seçildi. İki farklı fotoğraf seç."
                            PhotoPair.Result.Failed->message="Görseller okunamadı. En fazla 12 MB boyutunda JPEG veya PNG seç."
                        }
                        busy=false
                    }
                }
            }
        }
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")){dest->
        val a=first;val b=second;val jpeg=preview?.jpeg
        if(dest==null||a==null||b==null||jpeg==null){
            busy=false
            if(layout!=null)message="Kayıt iptal edildi."
        }else{
            scope.launch{
                val saved=withContext(Dispatchers.IO){
                    !PhotoPair.same(b,dest)&&PhotoCopy.writeBytes(resolver,a,dest,jpeg)
                }
                message=if(saved)"Birleştirilmiş fotoğraf kaydedildi." else "Yeni fotoğraf kaydedilemedi."
                busy=false
            }
        }
    }
    if(layout==null)return
    val ready=preview
    if(message!=null){
        AlertDialog(onDismissRequest=close,title={Text("Fotoğraf birleştirme")},text={Text(message.orEmpty())},
            confirmButton={TextButton(onClick=close){Text("Kapat")}})
    }else if(ready!=null){
        AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Birleştirilmiş fotoğraf")},text={Column{
            Image(ready.preview.asImageBitmap(),"Birleştirilmiş fotoğraf önizlemesi",Modifier.fillMaxWidth().heightIn(max=240.dp))
            Text(ready.plan.width.toString()+" × "+ready.plan.height+" piksel")
            Text("Yeni JPEG oluşturulur. Orijinaller değişmez.")
        }},confirmButton={TextButton(enabled=!busy,onClick={
            busy=true
            if(runCatching{save.launch("orbit-birlestirilmis-fotograf.jpg")}.isFailure){
                busy=false;message="Kayıt seçici açılamadı."
            }
        }){Text("Yeni JPEG kaydet")}},dismissButton={TextButton(enabled=!busy,onClick=close){Text("Vazgeç")}})
    }else{
        val instruction=if(first==null){
            if(layout==PhotoPair.Layout.SIDE)"Solda duracak fotoğrafı seç." else "Üstte duracak fotoğrafı seç."
        }else{
            if(layout==PhotoPair.Layout.SIDE)"Sağda duracak fotoğrafı seç." else "Altta duracak fotoğrafı seç."
        }
        AlertDialog(properties=DialogProperties(dismissOnClickOutside=false),onDismissRequest={if(!busy)close()},title={Text("Fotoğrafları birleştir")},text={Column{
            Text(layout.label);Text(if(busy)"Görseller hazırlanıyor…" else instruction)
        }},confirmButton={TextButton(enabled=!busy,onClick={
            busy=true
            if(runCatching{open.launch(arrayOf("image/jpeg","image/png"))}.isFailure){
                busy=false;message="Fotoğraf seçici açılamadı."
            }
        }){Text(if(first==null)"İlk fotoğrafı seç" else "İkinci fotoğrafı seç")}},
            dismissButton={TextButton(enabled=!busy,onClick=close){Text("Vazgeç")}})
    }
}