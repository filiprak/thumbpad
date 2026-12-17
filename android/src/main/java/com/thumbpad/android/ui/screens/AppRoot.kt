package com.thumbpad.android.ui.screens

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thumbpad.android.ui.state.AppViewModel
import com.thumbpad.android.ui.state.Screen
import com.thumbpad.android.ui.state.UpdateViewModel
import com.thumbpad.core.crypto.keyId
import com.thumbpad.core.pairing.PairingOffer
import com.thumbpad.ui.components.AppDialog
import com.thumbpad.ui.components.ButtonStyle
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.theme.ThumbpadTheme

/** Android 17 (API 37) made local-network access a runtime permission. */
private const val LOCAL_NETWORK_SDK = 37
private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

/**
 * Confirms a pairing link opened from outside the app. It may come from a web page rather than
 * the user's PC, so it names the PC and shows its key fingerprint to compare with the PC's screen.
 */
@Composable
private fun PairingLinkDialog(offer: PairingOffer, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val name = offer.name.ifBlank { "this computer" }
    AppDialog(
        title = "Pair with $name?",
        onDismiss = onDismiss,
        buttons = {
            PillButton("Cancel", onDismiss, style = ButtonStyle.Secondary)
            PillButton("Pair", onConfirm, style = ButtonStyle.Primary)
        },
    ) {
        Text(
            "Only pair if you just scanned the code Thumbpad shows on your computer, and the key " +
                "below matches the one under that code. Anything you type goes to this computer.",
            style = ThumbpadTheme.type.bodySmall,
            color = ThumbpadTheme.colors.textSecondary,
        )
        Text(
            "Key " + keyId(offer.publicKey).chunked(4).joinToString(" "),
            style = ThumbpadTheme.type.mono,
            color = ThumbpadTheme.colors.textPrimary,
        )
    }
}

@Composable
fun AppRoot(vm: AppViewModel, updates: UpdateViewModel = viewModel()) {
    val context = LocalContext.current
    val stack by vm.stack.collectAsStateWithLifecycle()
    val screen = stack.last()
    val pendingLink by vm.pendingLink.collectAsStateWithLifecycle()

    var networkAllowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < LOCAL_NETWORK_SDK ||
                ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED
        )
    }
    val askNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { networkAllowed = it }
    LaunchedEffect(Unit) { if (!networkAllowed) askNetwork.launch(LOCAL_NETWORK_PERMISSION) }

    // Look for PCs while the app is visible
    LifecycleStartEffect(networkAllowed) {
        if (networkAllowed) vm.startDiscovery()
        onStopOrDispose { vm.stopDiscovery() }
    }

    BackHandler(enabled = stack.size > 1) { vm.back() }
    BackHandler(enabled = pendingLink != null) { vm.dismissPairingLink() }

    Box(Modifier.fillMaxSize().background(ThumbpadTheme.colors.background)) {
        when (screen) {
            Screen.Home -> HomeScreen(
                vm = vm,
                updates = updates,
                networkAllowed = networkAllowed,
                onAllowNetwork = { askNetwork.launch(LOCAL_NETWORK_PERMISSION) },
            )
            Screen.Scan -> ScanScreen(onBack = vm::back, onScanned = vm::onScanned)
            Screen.Settings -> SettingsScreen(vm, updates)
            is Screen.Touchpad -> TouchpadScreen(vm, screen, onScanAgain = { vm.back(); vm.open(Screen.Scan) })
        }
        pendingLink?.let { offer ->
            PairingLinkDialog(offer, onConfirm = vm::confirmPairingLink, onDismiss = vm::dismissPairingLink)
        }
    }
}
