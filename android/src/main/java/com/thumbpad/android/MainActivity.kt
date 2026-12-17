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
     * A pairing code opened as a link (the phone's own camera app scanned the QR code). Any web
     * page or app can open such a link, with the key of a PC of its choosing, so the user confirms
     * it first (PC name and key fingerprint) instead of it connecting right away.
     */
    private fun handleLink(intent: Intent?) {
        val data = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        PairingOffer.parse(data)?.let(vm::onPairingLink)
    }
}
