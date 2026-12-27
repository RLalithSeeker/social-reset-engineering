package com.socialreset.app.ui.people

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.socialreset.app.R
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.PlainCard
import java.util.concurrent.Executors

/** The text of a QR code in a picture given as brightness only, or null. [stride] is the length of a row in memory. */
internal fun readQr(brightness: ByteArray, stride: Int, width: Int, height: Int): String? = try {
    val source = PlanarYUVLuminanceSource(brightness, stride, height, 0, 0, width, height, false)
    QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
} catch (_: ReaderException) {
    null
}

private fun ImageProxy.qrText(): String? {
    val plane = planes[0]
    val bytes = ByteArray(plane.rowStride * height)
    plane.buffer.get(bytes, 0, minOf(plane.buffer.remaining(), bytes.size))
    return readQr(bytes, plane.rowStride, width, height)
}

private fun Context.mayUseCamera() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun Context.wouldExplain() =
    ActivityCompat.shouldShowRequestPermissionRationale(this as Activity, Manifest.permission.CAMERA)

/** Reads a pairing code. The pictures are looked at on this phone and thrown away. Without a camera only the words remain. */
@Composable
internal fun ColumnScope.CodeCamera(askAtOnce: Boolean, onText: (String) -> Unit) {
    val context = LocalContext.current
    val hasCamera = remember { context.packageManager.run { hasSystemFeature(PackageManager.FEATURE_CAMERA) || hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT) } }
    var allowed by remember { mutableStateOf(context.mayUseCamera()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // Set by a tap while Android gives no hint that it would still ask.
    var mayBeFinal by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        // After a second no Android does not ask any more; then only the settings can change it.
        if (!it && mayBeFinal && !context.wouldExplain()) context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        )
        mayBeFinal = false
    }
    // The answer can also be changed in the settings.
    OnResume { allowed = context.mayUseCamera() }
    LaunchedEffect(Unit) {
        if (askAtOnce && hasCamera && !allowed && !asked) {
            asked = true
            ask.launch(Manifest.permission.CAMERA)
        }
    }
    Body(stringResource(if (hasCamera) R.string.b_pair_scan_text else R.string.b_pair_enter_text))
    Spacer(Modifier.height(16.dp))
    if (!hasCamera) return
    if (allowed) {
        PlainCard(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 280.dp).fillMaxWidth()) {
            Box(Modifier.padding(2.dp)) { Viewfinder(onText) }
        }
    } else {
        PersonButton(
            stringResource(R.string.b_pair_camera),
            onClick = {
                mayBeFinal = !context.wouldExplain()
                ask.launch(Manifest.permission.CAMERA)
            },
            Modifier.fillMaxWidth(), icon = null,
        )
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Viewfinder(onText: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val found by rememberUpdatedState(onText)
    val controller = remember { LifecycleCameraController(context) }
    DisposableEffect(controller, owner) {
        val worker = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val back = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA)
        controller.cameraSelector = if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        controller.setImageAnalysisAnalyzer(worker) { picture ->
            val text = picture.use { it.qrText() }
            if (text != null) main.execute { found(text) }
        }
        controller.bindToLifecycle(owner)
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            worker.shutdown()
        }
    }
    val words = stringResource(R.string.b_pair_camera_picture)
    AndroidView(
        factory = {
            PreviewView(it).apply {
                // A TextureView: the other kind ignores the round corners.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                this.controller = controller
            }
        },
        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).semantics { contentDescription = words },
    )
}
