package com.universal.agent

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.universal.agent.core.FilteredFilePicker

/** Hand off the actual selection to Android and the user. Never open, persist or share the URI. */
class FilteredPickerActivity : ComponentActivity() {
    private val picker=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){ result ->
        if(result.resultCode==Activity.RESULT_OK){
            Toast.makeText(this,"File selected. Zerage did not read its contents.",Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        if(savedInstanceState!=null)return
        val kind=FilteredFilePicker.Kind.entries.singleOrNull {
            it.name==intent.getStringExtra(FilteredFilePicker.extraKind)
        } ?: run{finish();return}
        val intent=FilteredFilePicker.build(kind,packageManager) ?: run{finish();return}
        try { picker.launch(intent) } catch (_:RuntimeException){finish()}
    }
}
