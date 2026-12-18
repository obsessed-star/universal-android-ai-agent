package com.universal.agent.core

import android.net.Uri
import android.provider.DocumentsContract

/** Honors provider identity as well as the document ID, even through a tree URI. */
internal object SelectedDocument {
    fun same(a:Uri,b:Uri):Boolean=a==b ||
        (a.scheme=="content" && b.scheme=="content" && !a.authority.isNullOrBlank() &&
            a.authority==b.authority && runCatching{
                DocumentsContract.getDocumentId(a)==DocumentsContract.getDocumentId(b)
            }.getOrDefault(false))
}
