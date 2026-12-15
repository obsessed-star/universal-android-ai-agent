package com.universal.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.agent.core.ReadingScale

/** The scale is scoped to the dialog; system and app typography stay unchanged. */
@Composable
internal fun LargePrintDialog(text:String,onClose:()->Unit){
    var size by remember(text){mutableStateOf(ReadingScale.EXTRA_LARGE)}
    AlertDialog(onDismissRequest=onClose,title={Text("Büyük yazıyla okuma")},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("Bu görünüm: "+size.sp+" sp")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    TextButton(onClick={size=size.smaller()},enabled=size!=ReadingScale.LARGE){Text("Küçült")}
                    TextButton(onClick={size=size.bigger()},enabled=size!=ReadingScale.MAXIMUM){Text("Büyüt")}
                }
                Box(Modifier.fillMaxWidth().heightIn(max=290.dp).verticalScroll(rememberScrollState())
                    .background(Color.Black).padding(12.dp)){
                    Text(text,color=Color.White,fontSize=size.sp.sp,lineHeight=(size.sp*1.25f).sp,
                        softWrap=true)
                }
            }
        },
        confirmButton={TextButton(onClick=onClose){Text("Kapat")}})
}
