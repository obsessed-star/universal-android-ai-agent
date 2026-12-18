package com.universal.agent.core

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.IOException

/** Analyzes a bounded header only, without allocating or displaying a bitmap. */
internal object AndroidImageFacts {
    fun inspect(resolver:ContentResolver,uri:Uri):ImageFacts.Facts? {
        if(uri.scheme!="content" || uri.authority.isNullOrEmpty())return null
        return try{
            val header=resolver.openInputStream(uri)?.use{ImageFacts.header(it)} ?: return null
            if(header.bytes.isEmpty()) return null

            val size=if(header.reachedEnd)header.bytes.size.toLong() else {
                runCatching{
                    resolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use{c->
                        val index=c.getColumnIndex(OpenableColumns.SIZE)
                        if(index>=0 && c.moveToFirst() && !c.isNull(index))
                            c.getLong(index).takeIf{it>=header.bytes.size.toLong()} else null
                    }
                }.getOrNull()
            }
            decode(header,size)
        }catch(_:IOException){null}catch(_:SecurityException){null}catch(_:IllegalArgumentException){null}
    }

    internal fun decode(header:ImageFacts.Header,size:Long?):ImageFacts.Facts?{
        if(header.bytes.isEmpty())return null
        val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(header.bytes,0,header.bytes.size,options)
        return ImageFacts.summarize(options.outWidth,options.outHeight,options.outMimeType,size)
    }
}