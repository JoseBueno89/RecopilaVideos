package com.recopilavideos.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import com.recopilavideos.app.ui.RecopilaRoot
import com.recopilavideos.app.work.Notifications

class MainActivity : ComponentActivity() {

    private val container get() = (application as RecopilaApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { RecopilaRoot(container) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val inbox = container.inbox
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val type = intent.type.orEmpty()
                if (type.startsWith("video/")) {
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                        ?.let { inbox.post(IncomingEvent.SharedVideos(listOf(it))) }
                } else {
                    val text = listOfNotNull(
                        intent.getStringExtra(Intent.EXTRA_TEXT),
                        intent.getStringExtra(Intent.EXTRA_SUBJECT)
                    ).joinToString(" ")
                    if (text.isNotBlank()) inbox.post(IncomingEvent.SharedText(text))
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (!uris.isNullOrEmpty()) inbox.post(IncomingEvent.SharedVideos(uris))
            }
            else -> {
                val target = intent.getStringExtra(Notifications.EXTRA_OPEN)
                if (target != null) {
                    val id = intent.getLongExtra(Notifications.EXTRA_VIDEO_ID, -1).takeIf { it >= 0 }
                    inbox.post(IncomingEvent.Open(target, id))
                }
            }
        }
    }
}
