package com.btcompany.btdocuments

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.btcompany.btdocuments.data.files.OpenRequest
import com.btcompany.btdocuments.ui.BtDocumentsApp

/**
 * Single-activity host. ACTION_VIEW intents (system "Open with…") are converted
 * to [OpenRequest]s and forwarded into the Compose navigation graph.
 */
class MainActivity : ComponentActivity() {

    private val intentRequest: MutableState<OpenRequest?> = mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        intentRequest.value = intent.toOpenRequest()
        setContent {
            BtDocumentsApp(intentRequest = intentRequest)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentRequest.value = intent.toOpenRequest()
    }

    private fun Intent.toOpenRequest(): OpenRequest? {
        if (action != Intent.ACTION_VIEW) return null
        val uri: Uri = data ?: return null
        return OpenRequest(uri = uri.toString(), title = null, mime = type)
    }
}
