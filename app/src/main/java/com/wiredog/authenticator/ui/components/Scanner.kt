package com.wiredog.authenticator.ui.components

import com.wiredog.authenticator.ui.theme.wdStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.wiredog.authenticator.demo.Demo
import com.wiredog.authenticator.services.Qr
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import java.util.concurrent.Executors

/** White card with a QR code. */
@Composable
fun QrCard(text: String, side: Dp = 240.dp) {
    val image = remember(text) { Qr.image(text)?.asImageBitmap() }
    Box(
        Modifier.size(side).background(Color.White, RoundedCornerShape(12.dp)).padding(14.dp)
            .semantics { contentDescription = "QR code" },
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, null, Modifier.size(side - 28.dp), filterQuality = FilterQuality.None)
        } else {
            Txt("Couldn't make the QR code", 15f, color = WD.ink)
        }
    }
}

private class Reader(private val onText: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.CHARACTER_SET to "UTF-8"))
    }
    private var buffer = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        image.use {
            // The first plane is the brightness, which is all a QR code needs. Rotation doesn't matter to the reader.
            val plane = it.planes[0]
            val data = plane.buffer
            val needed = maxOf(data.remaining(), plane.rowStride * it.height)
            if (buffer.size < needed) buffer = ByteArray(needed)
            data.get(buffer, 0, data.remaining())
            val source = PlanarYUVLuminanceSource(buffer, plane.rowStride, it.height, 0, 0, it.width, it.height, false)
            val text = runCatching { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text }.getOrNull()
            reader.reset()
            if (text != null) onText(text)
        }
    }
}

/** The camera, reading QR codes. Nothing is saved or sent. */
@Composable
private fun QrCamera(onText: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val report by rememberUpdatedState(onText)
    val view = remember {
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }
    DisposableEffect(owner) {
        val executor = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        var last = ""
        var lastAt = 0L
        var closed = false
        val future = ProcessCameraProvider.getInstance(context)
        val preview = Preview.Builder().build()
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        analysis.setAnalyzer(executor, Reader { text ->
            main.execute {
                // The same code stays in view for many frames: report it once every two seconds at most.
                val now = System.currentTimeMillis()
                if (!closed && (text != last || now - lastAt > 2000)) {
                    last = text
                    lastAt = now
                    report(text)
                }
            }
        })
        future.addListener({
            if (closed) return@addListener
            runCatching {
                val provider = future.get()
                preview.surfaceProvider = view.surfaceProvider
                val camera = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else CameraSelector.DEFAULT_FRONT_CAMERA
                provider.bindToLifecycle(owner, camera, preview, analysis)
            }
        }, main)
        onDispose {
            closed = true
            analysis.clearAnalyzer()
            if (future.isDone) runCatching { future.get().unbind(preview, analysis) }
            executor.shutdown()
        }
    }
    AndroidView({ view }, modifier)
}

@Composable
fun CornerMarks(side: Dp = 240.dp) {
    Canvas(Modifier.size(side)) {
        val w = size.width
        val h = size.height
        val l = 40.dp.toPx()
        val r = 12.dp.toPx()
        val path = Path().apply {
            moveTo(0f, l); lineTo(0f, r); quadraticTo(0f, 0f, r, 0f); lineTo(l, 0f)
            moveTo(w - l, 0f); lineTo(w - r, 0f); quadraticTo(w, 0f, w, r); lineTo(w, l)
            moveTo(w, h - l); lineTo(w, h - r); quadraticTo(w, h, w - r, h); lineTo(w - l, h)
            moveTo(l, h); lineTo(r, h); quadraticTo(0f, h, 0f, h - r); lineTo(0f, h - l)
        }
        drawPath(path, Color.White, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** True once the person has refused the camera, so the screen can offer the system settings. */
class CameraState {
    var allowed by mutableStateOf<Boolean?>(null)
}

/** The scanner with four white corner marks and a line of instruction, or the camera-off explanation. */
@Composable
fun ScannerArea(
    instruction: String,
    modifier: Modifier = Modifier,
    camera: CameraState = remember { CameraState() },
    onText: (String) -> Unit,
) {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camera.allowed = it }
    LaunchedEffect(Unit) {
        if (Demo.showsCamera) return@LaunchedEffect
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            camera.allowed = true
        } else {
            request.launch(Manifest.permission.CAMERA)
        }
    }
    // Coming back from the system settings.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            ) camera.allowed = true
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    Box(modifier.fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
        if (Demo.showsCamera) {
            Demo.Camera(instruction)
        } else if (camera.allowed == true) {
            QrCamera(onText, Modifier.matchParentSize())
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                CornerMarks()
                if (instruction.isNotEmpty()) {
                    BasicText(
                        instruction, Modifier.padding(horizontal = 32.dp),
                        // Readable over a bright picture.
                        style = wdStyle(17f, align = TextAlign.Center).copy(shadow = Shadow(Color.Black, blurRadius = 12f)),
                    )
                }
            }
        } else if (camera.allowed == false) {
            Hero(
                "The camera is off for this app", "Turn it on in Settings, or add the code another way.",
                icon = Icon.CAMERA, color = WD.text2,
            )
        }
    }
}
