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
                uri==null->{message="Photo selection canceled.";busy=false}
                a==null->{first=uri;busy=false}
                PhotoPair.same(a,uri)->{message="You selected the same file twice. Choose two different photos.";busy=false}
                else->{
                    second=uri
                    scope.launch{
                        val result=withContext(Dispatchers.IO){PhotoPair.create(resolver,a,uri,layout)}
                        when(result){
                            is PhotoPair.Result.Ready->preview=result.copy
                            PhotoPair.Result.Duplicate->message="You selected the same file twice. Choose two different photos."
                            PhotoPair.Result.Failed->message="Could not read the images. Choose JPEG or PNG files up to 12 MB each."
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
            if(layout!=null)message="Save canceled."
        }else{
            scope.launch{
                val saved=withContext(Dispatchers.IO){
                    !PhotoPair.same(b,dest)&&PhotoCopy.writeBytes(resolver,a,dest,jpeg)
                }
                message=if(saved)"Combined photo saved." else "Could not save the new photo."
                busy=false
            }
        }
    }
    if(layout==null)return
    val ready=preview
    if(message!=null){
        AlertDialog(onDismissRequest=close,title={Text("Combine photos")},text={Text(message.orEmpty())},
            confirmButton={TextButton(onClick=close){Text("Close")}})
    }else if(ready!=null){
        AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Combined photo")},text={Column{
            Image(ready.preview.asImageBitmap(),"Preview of the combined photo",Modifier.fillMaxWidth().heightIn(max=240.dp))
            Text(ready.plan.width.toString()+" × "+ready.plan.height+" pixels")
            Text("Zerage will create a new JPEG and keep the originals unchanged.")
        }},confirmButton={TextButton(enabled=!busy,onClick={
            busy=true
            if(runCatching{save.launch("orbit-combined-photo.jpg")}.isFailure){
                busy=false;message="Could not open the save dialog."
            }
        }){Text("Save new JPEG")}},dismissButton={TextButton(enabled=!busy,onClick=close){Text("Cancel")}})
    }else{
        val instruction=if(first==null){
            if(layout==PhotoPair.Layout.SIDE)"Choose the photo for the left side." else "Choose the top photo."
        }else{
            if(layout==PhotoPair.Layout.SIDE)"Choose the photo for the right side." else "Choose the bottom photo."
        }
        AlertDialog(properties=DialogProperties(dismissOnClickOutside=false),onDismissRequest={if(!busy)close()},title={Text("Combine photos")},text={Column{
            Text(layout.label);Text(if(busy)"Preparing images…" else instruction)
        }},confirmButton={TextButton(enabled=!busy,onClick={
            busy=true
            if(runCatching{open.launch(arrayOf("image/jpeg","image/png"))}.isFailure){
                busy=false;message="Could not open the photo picker."
            }
        }){Text(if(first==null)"Choose first photo" else "Choose second photo")}},
            dismissButton={TextButton(enabled=!busy,onClick=close){Text("Cancel")}})
    }
}