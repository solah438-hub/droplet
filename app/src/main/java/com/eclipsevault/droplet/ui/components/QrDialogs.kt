package com.eclipsevault.droplet.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Camera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.eclipsevault.droplet.core.qr.QrCodeCodec
import com.eclipsevault.droplet.core.qr.QrFrameDecoder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrShareDialog(
    title: String,
    payload: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val qrBitmap = remember(payload) {
        runCatching { QrCodeCodec.encodeToBitmap(payload, targetSizePx = 720) }.getOrNull()
    }
    var copied by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.QrCode2, contentDescription = null) },
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (qrBitmap != null) {
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Magnet QR code",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth(0.85f)
                                .aspectRatio(1f)
                                .padding(10.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Magnet URI exceeds QR Version 16 capacity (${payload.length} bytes). You can still copy the URI below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }

                Text(
                    text = payload,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Magnet URI", payload))
                    copied = true
                },
                modifier = Modifier.testTag("qr_copy_btn")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (copied) "Copied!" else "Copy Magnet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun QrScannerDialog(
    onQrDecoded: (String) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Scan magnet QR",
    instruction: String = "Point the camera at a magnet QR code or choose an image.",
    accepts: (String) -> Boolean = { true }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var statusText by remember(instruction) { mutableStateOf(instruction) }
    var zoomed by remember { mutableStateOf(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val decodedOnce = remember { AtomicBoolean(false) }
    val camera = remember { QrCameraUseCases() }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            statusText = "Camera permission denied. You can still pick a QR image from your gallery."
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            executor.execute {
                val decoded = runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1800) inSampleSize *= 2
                    }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                        ?.let { bmp -> QrFrameDecoder().decode(bmp) }
                }.getOrNull()
                ContextCompat.getMainExecutor(context).execute deliver@{
                    if (camera.closed) return@deliver
                    if (!decoded.isNullOrBlank() && accepts(decoded)) {
                        if (decodedOnce.compareAndSet(false, true)) onQrDecoded(decoded)
                    } else {
                        statusText = "No matching QR code was found in the image."
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            camera.close()
            executor.shutdownNow()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (hasCameraPermission) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(16.dp))
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    if (camera.closed) return@addListener
                                    val provider = runCatching { cameraProviderFuture.get() }.getOrNull()
                                        ?: return@addListener
                                    val preview = Preview.Builder().build().apply {
                                        surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analyzer = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                                            ResolutionStrategy(android.util.Size(1280, 720),
                                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                                        ).build())
                                        .build()
                                    val decoder = QrFrameDecoder()
                                    analyzer.setAnalyzer(executor) { imageProxy ->
                                        try {
                                            if (decodedOnce.get()) return@setAnalyzer
                                            val plane = imageProxy.planes.firstOrNull() ?: return@setAnalyzer
                                            val width = imageProxy.width
                                            val height = imageProxy.height
                                            val rowStride = plane.rowStride
                                            val buf = plane.buffer
                                            val yBytes = ByteArray(width * height)
                                            if (rowStride == width) {
                                                buf.get(yBytes)
                                            } else {
                                                val rowBuf = ByteArray(rowStride)
                                                for (r in 0 until height) {
                                                    buf.position(r * rowStride)
                                                    val remaining = buf.remaining()
                                                    val toRead = minOf(rowStride, remaining)
                                                    buf.get(rowBuf, 0, toRead)
                                                    System.arraycopy(rowBuf, 0, yBytes, r * width, minOf(width, toRead))
                                                }
                                            }
                                            val decoded = decoder.decode(yBytes, width, height)
                                            if (!decoded.isNullOrBlank() && accepts(decoded) && decodedOnce.compareAndSet(false, true)) {
                                                ContextCompat.getMainExecutor(ctx).execute {
                                                    if (!camera.closed) onQrDecoded(decoded)
                                                }
                                            }
                                        } catch (_: java.nio.BufferUnderflowException) {
                                            // Some camera frames are truncated during start-up or teardown.
                                        } finally {
                                            imageProxy.close()
                                        }
                                    }
                                    runCatching {
                                        val bound = provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            analyzer
                                        )
                                        camera.bound = bound
                                        camera.provider = provider
                                        camera.preview = preview
                                        camera.analysis = analyzer
                                        previewView.setOnTouchListener { view, event ->
                                            if (event.action == MotionEvent.ACTION_UP) {
                                                camera.focus(previewView, event.x, event.y)
                                                view.performClick()
                                            }
                                            true
                                        }
                                        previewView.post {
                                            camera.focus(previewView, previewView.width / 2f, previewView.height / 2f)
                                        }
                                    }.onFailure { statusText = "Could not start the camera. You can still choose a QR image." }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            Modifier.align(Alignment.Center).size(170.dp)
                                .border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                        )
                    }
                    TextButton(onClick = { if (camera.zoom(!zoomed)) zoomed = !zoomed }) {
                        Text(if (zoomed) "Use 1× camera" else "Zoom to 2×")
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                Text("Enable Camera Permission")
                            }
                        }
                    }
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("qr_pick_image_btn")
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan QR from Gallery Image")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private class QrCameraUseCases {
    var bound: Camera? = null
    var provider: ProcessCameraProvider? = null
    var preview: Preview? = null
    var analysis: ImageAnalysis? = null
    var closed = false
        private set

    fun focus(view: PreviewView, x: Float, y: Float) {
        val camera = bound ?: return
        if (closed || view.width == 0 || view.height == 0) return
        val point = view.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS).build()
        if (camera.cameraInfo.isFocusMeteringSupported(action)) camera.cameraControl.startFocusAndMetering(action)
    }

    fun zoom(zoomIn: Boolean): Boolean {
        val camera = bound ?: return false
        val state = camera.cameraInfo.zoomState.value ?: return false
        if (state.maxZoomRatio < 2f && zoomIn) return false
        camera.cameraControl.setZoomRatio(if (zoomIn) 2f else 1f)
        return true
    }

    fun close() {
        closed = true
        bound = null
        analysis?.clearAnalyzer()
        val useCases = listOfNotNull(preview, analysis)
        if (useCases.isNotEmpty()) provider?.unbind(*useCases.toTypedArray())
    }
}
