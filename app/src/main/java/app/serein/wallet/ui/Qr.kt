package app.serein.wallet.ui

import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import app.serein.wallet.core.FrameSoftener
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import zxingcpp.BarcodeReader

/** A QR code, drawn black on white for every scanner to read. */
@Composable
fun QrImage(text: String, size: Dp = 260.dp) {
    val bmp = remember(text) {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1))
        val b = Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ARGB_8888)
        for (x in 0 until m.width) for (y in 0 until m.height) b.setPixel(x, y, if (m[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
        b.asImageBitmap()
    }
    Box(Modifier.clip(Shape).background(Color.White).padding(14.dp)) {
        Image(bmp, contentDescription = stringResource(R.string.qr_cd), filterQuality = FilterQuality.None, modifier = Modifier.size(size))
    }
}

/** Camera view that reads the first QR code it sees. Asks for the camera only now, and only for this. */
@Composable
fun QrScanner(onResult: (String) -> Unit) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok; refused = !ok }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    if (!granted) {
        Text(
            stringResource(if (refused) R.string.qr_refused else R.string.qr_allow),
            style = MaterialTheme.typography.bodyLarge,
        )
        return
    }
    val owner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    var done by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    Column {
        AndroidView(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(Shape),
            factory = { c ->
                val view = PreviewView(c)
                val future = ProcessCameraProvider.getInstance(c)
                future.addListener({
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                    // zxing-cpp reads the dotted, white-on-black codes that wallets in dark mode show.
                    val reader = BarcodeReader(
                        BarcodeReader.Options(
                            formats = setOf(BarcodeReader.Format.QR_CODE),
                            tryHarder = true,
                            tryInvert = true,
                            tryDownscale = true,
                        ),
                    )
                    val softener = FrameSoftener()
                    var raw = ByteArray(0)
                    var soft: Bitmap? = null
                    var frame = 0
                    fun firstText(found: List<BarcodeReader.Result>) = found.firstNotNullOfOrNull { r -> r.text?.takeIf { it.isNotBlank() } }
                    // Sharper frames than the 640x480 default, so a dense code read from another screen still comes out.
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                                .build(),
                        )
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    analysis.setAnalyzer(executor) { image ->
                        try {
                            var text = runCatching { firstText(reader.read(image)) }.getOrNull()
                            if (text == null) runCatching {
                                // Sharp dots can stay apart; a slightly blurred copy (two blur sizes, one per frame)
                                // merges them back into squares.
                                val plane = image.planes[0]
                                val w = image.width
                                val h = image.height
                                val buf = plane.buffer.duplicate().apply { rewind() }
                                if (raw.size != buf.remaining()) raw = ByteArray(buf.remaining())
                                buf.get(raw)
                                val radius = if (frame++ % 2 == 0) 3 else 5
                                val blurred = softener.soften(raw, plane.rowStride, w, h, radius) ?: return@runCatching
                                val bmp = soft?.takeIf { it.width == w && it.height == h }
                                    ?: Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).also { soft = it }
                                val packed = if (bmp.rowBytes == w) blurred else ByteArray(bmp.rowBytes * h).also { p ->
                                    for (y in 0 until h) System.arraycopy(blurred, y * w, p, y * bmp.rowBytes, w)
                                }
                                bmp.copyPixelsFromBuffer(ByteBuffer.wrap(packed, 0, bmp.rowBytes * h))
                                text = firstText(reader.read(bmp))
                            }
                            if (text != null && !done) {
                                done = true
                                ContextCompat.getMainExecutor(c).execute { onResult(text) }
                            }
                        } finally {
                            image.close()
                        }
                    }
                    runCatching {
                        provider.unbindAll()
                        provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    }
                }, ContextCompat.getMainExecutor(c))
                view
            },
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.qr_aim), style = MaterialTheme.typography.bodyLarge)
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { ProcessCameraProvider.getInstance(ctx).get().unbindAll() } }
    }
}

