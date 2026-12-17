package com.thumbpad.android.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.thumbpad.core.pairing.PairingOffer
import com.thumbpad.ui.components.Banner
import com.thumbpad.ui.components.Notice
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.components.Tone
import com.thumbpad.ui.components.TopBar
import com.thumbpad.ui.theme.ThumbpadTheme
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

/** Camera preview that scans the PC's pairing QR code. */
@Composable
fun ScanScreen(onBack: () -> Unit, onScanned: (PairingOffer) -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        denied = !it
    }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }

    var wrongCode by remember { mutableStateOf(false) }
    LaunchedEffect(wrongCode) {
        if (wrongCode) {
            delay(2_500)
            wrongCode = false
        }
    }
    val latestOnScanned by rememberUpdatedState(onScanned)
    var done by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        if (granted) {
            CameraPreview(onText = { text ->
                if (done) return@CameraPreview
                val offer = PairingOffer.parse(text)
                if (offer != null) {
                    done = true
                    latestOnScanned(offer)
                } else {
                    wrongCode = true
                }
            })
            // Frame
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(ThumbpadTheme.sizes.scanFrame)
                    .border(ThumbpadTheme.sizes.progressStroke, ThumbpadTheme.colors.accent, ThumbpadTheme.shapes.card)
            )
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            TopBar("Pair a computer", onBack, Modifier.background(ThumbpadTheme.colors.scrim))
            if (!granted) {
                Box(Modifier.weight(1f).padding(ThumbpadTheme.spacing.screen), contentAlignment = Alignment.Center) {
                    Banner(
                        title = "Camera needed to scan",
                        message = "Thumbpad uses the camera only to read the pairing code shown on your computer.",
                        tone = if (denied) Tone.Error else Tone.Pending,
                        icon = Icons.Filled.Warning,
                    ) { PillButton("Allow camera", { ask.launch(Manifest.permission.CAMERA) }) }
                }
            } else {
                Box(Modifier.weight(1f))
                Text(
                    "On your computer, open Thumbpad and click “Pair a phone”, then point the camera at the code.",
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(ThumbpadTheme.spacing.lg)
                        .background(ThumbpadTheme.colors.scrim, ThumbpadTheme.shapes.card)
                        .padding(ThumbpadTheme.spacing.lg),
                    style = ThumbpadTheme.type.bodySmall,
                    color = ThumbpadTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (wrongCode) {
            Notice("That's not a Thumbpad pairing code", Modifier.align(Alignment.Center).padding(top = ThumbpadTheme.sizes.scanFrame + ThumbpadTheme.spacing.xxxl))
        }
    }
}

@Composable
private fun CameraPreview(onText: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(onText)
    val executor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    LaunchedEffect(Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        val provider = suspendCancellableCoroutine { cont ->
            future.addListener({ cont.resume(future.get()) }, ContextCompat.getMainExecutor(context))
        }
        val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        val reader = MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true))
        }
        analysis.setAnalyzer(executor) { image ->
            decode(reader, image)?.let { text -> previewView.post { latest(text) } }
            image.close()
        }
        provider.unbindAll()
        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
            executor.shutdown()
        }
    }
    AndroidView({ previewView }, Modifier.fillMaxSize())
}

/** Reads a QR code from the luminance (Y) plane of a camera frame. */
private fun decode(reader: MultiFormatReader, image: ImageProxy): String? {
    val plane = image.planes[0]
    val buffer = plane.buffer
    val data = ByteArray(buffer.remaining()).also { buffer.get(it) }
    val rowStride = plane.rowStride
    val height = image.height
    if (data.size < rowStride * (height - 1) + image.width) return null
    val source = PlanarYUVLuminanceSource(data, rowStride, height, 0, 0, image.width, height, false)
    return try {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: NotFoundException) {
        null
    } catch (_: Exception) {
        null
    } finally {
        reader.reset()
    }
}
