package com.thumbpad.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.thumbpad.android.ui.screens.AppRoot
import com.thumbpad.android.ui.state.AppViewModel
import com.thumbpad.core.pairing.PairingOffer
import com.thumbpad.ui.theme.ThumbpadTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (savedInstanceState == null) handleLink(intent)
        setContent { ThumbpadTheme { AppRoot(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /**
     * A pairing code opened as a link (the phone's own camera app scanned the QR code): same as
     * scanning it in Thumbpad. Pairing still needs the one-time secret, so a link alone can't
     * make a PC trust this phone.
     */
    private fun handleLink(intent: Intent?) {
        val data = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        PairingOffer.parse(data)?.let(vm::onPairingLink)
    }
}
