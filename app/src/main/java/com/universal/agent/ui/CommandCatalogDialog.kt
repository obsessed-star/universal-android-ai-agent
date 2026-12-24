package com.universal.agent.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.agent.core.CommandCatalog

@Composable
internal fun CommandCatalogDialog(groups:List<CommandCatalog.Group>?,onClose:()->Unit){
    AlertDialog(
        onDismissRequest=onClose,
        title={Text("Zerage command guide")},
        text={
            Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                when{
                    groups==null -> Text("Try “Zerage commands: notes” or “What can Zerage do?” to see all examples.")
                    groups.isEmpty() -> Text("No examples found. Try another topic or open the full guide.")
                    else -> {
                        Text("These are examples. Opening the guide does not run any commands.")
                        for(group in groups){
                            Text(group.title,fontWeight=FontWeight.SemiBold)
                            SelectionContainer{
                                Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
                                    group.samples.forEach{Text(it)}
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton={TextButton(onClick=onClose){Text("Close")}}
    )
}
