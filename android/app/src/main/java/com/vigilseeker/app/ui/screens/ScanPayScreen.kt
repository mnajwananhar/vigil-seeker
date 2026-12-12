package com.vigilseeker.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.vigilseeker.app.R
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.HapticEngine
import java.util.concurrent.Executors

/**
 * Tab 2: Smart Camera Lens & Universal Inspector.
 * - Point camera at any Solana QR: token CA opens Safety Audit; wallet opens Wallet Check; Solana Pay opens Send.
 * - Clean shortcuts below paste bar: "My QR" (Receive) and "Check wallet" (Wallet X-Ray, PnL & History).
 */
@Composable
fun ScanPayScreen(
    isScannerActive: Boolean,
    onScannedText: (String) -> Unit,
    onOpenReceive: () -> Unit,
    onOpenWalletInspector: () -> Unit,
) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val keyboard = LocalSoftwareKeyboardController.current

    var torchEnabled by remember { mutableStateOf(false) }
    var manualInput by remember { mutableStateOf("") }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionRequestedOnce by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        permissionRequestedOnce = true
    }

    val permanentlyDenied = !hasCameraPermission &&
        permissionRequestedOnce &&
        activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (hasCameraPermission) {
            BorderlessCameraQrPreview(
                isActive = isScannerActive,
                torchEnabled = torchEnabled,
                onQrDetected = { raw ->
                    HapticEngine.pulseApertureLock(ctx)
                    onScannedText(raw)
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // Clean 3-state Camera Permission Surface
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VigilPalette.Canvas)
                    .padding(horizontal = 32.dp)
                    .padding(bottom = 120.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(VigilPalette.SurfaceMid),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_scan),
                        contentDescription = null,
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = if (permanentlyDenied) "Camera access disabled" else "Scan any Solana QR",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (permanentlyDenied) {
                        "Enable camera access in Android settings to scan QR codes, or paste an address below."
                    } else {
                        "Point at a token QR to check safety, a wallet to inspect holdings, or a Solana Pay code to send SOL."
                    },
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(22.dp))
                if (permanentlyDenied) {
                    Button(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", ctx.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { ctx.startActivity(intent) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilPalette.Volt,
                            contentColor = VigilPalette.OnVolt,
                        ),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Open settings", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilPalette.Volt,
                            contentColor = VigilPalette.OnVolt,
                        ),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Allow camera", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Minimalist Optical Corner Brackets + Quiet Center Hint
        if (hasCameraPermission) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 86.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Canvas(modifier = Modifier.size(232.dp)) {
                    val len = 28.dp.toPx()
                    val sw = 2.5.dp.toPx()
                    val c = Color.White.copy(alpha = 0.92f)
                    drawLine(c, Offset(0f, 0f), Offset(len, 0f), sw, StrokeCap.Round)
                    drawLine(c, Offset(0f, 0f), Offset(0f, len), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width, 0f), Offset(size.width - len, 0f), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width, 0f), Offset(size.width, len), sw, StrokeCap.Round)
                    drawLine(c, Offset(0f, size.height), Offset(len, size.height), sw, StrokeCap.Round)
                    drawLine(c, Offset(0f, size.height), Offset(0f, size.height - len), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width, size.height), Offset(size.width - len, size.height), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - len), sw, StrokeCap.Round)
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = VigilPalette.Canvas.copy(alpha = 0.72f),
                ) {
                    Text(
                        text = "Scan a token QR, wallet, or Solana Pay code",
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Top Floating Chrome: Clean "Scan" Title + Torch Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (hasCameraPermission) VigilPalette.Canvas.copy(alpha = 0.72f) else VigilPalette.SurfaceLow,
            ) {
                Text(
                    text = "Scan",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }

            if (hasCameraPermission) {
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        torchEnabled = !torchEnabled
                    },
                    shape = CircleShape,
                    color = if (torchEnabled) VigilPalette.VoltContainer else VigilPalette.Canvas.copy(alpha = 0.72f),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(
                                if (torchEnabled) R.drawable.ic_v_torch_on else R.drawable.ic_v_torch_off,
                            ),
                            contentDescription = "Toggle flashlight",
                            tint = if (torchEnabled) VigilPalette.Volt else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // Bottom Floating Controls: Universal Input Bar + 2 Clean Shortcuts (My QR | Check wallet)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = VigilSpacing.bottomDockClearance + 4.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = VigilPalette.SurfaceLow.copy(alpha = 0.94f),
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (manualInput.isEmpty()) {
                            Text(
                                text = "Paste token CA, wallet, or .skr",
                                color = VigilPalette.InkMuted,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = manualInput,
                            onValueChange = { manualInput = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = VigilPalette.InkPrimary,
                                fontSize = 14.sp,
                                fontFamily = VigilFonts.Body,
                            ),
                            cursorBrush = SolidColor(VigilPalette.Volt),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    keyboard?.hide()
                                    if (manualInput.isNotBlank()) onScannedText(manualInput)
                                },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                if (clip.isNotBlank()) {
                                    HapticEngine.pulseTick(ctx)
                                    manualInput = clip
                                    onScannedText(clip)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_paste),
                            contentDescription = "Paste from clipboard",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Surface(
                        onClick = {
                            keyboard?.hide()
                            if (manualInput.isNotBlank()) {
                                HapticEngine.pulseTick(ctx)
                                onScannedText(manualInput)
                            }
                        },
                        shape = RoundedCornerShape(11.dp),
                        color = VigilPalette.Volt,
                    ) {
                        Text(
                            text = "Go",
                            color = VigilPalette.OnVolt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onOpenReceive()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceLow.copy(alpha = 0.92f),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_qr),
                            contentDescription = null,
                            tint = VigilPalette.InkPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "My QR",
                            color = VigilPalette.InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onOpenWalletInspector()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceLow.copy(alpha = 0.92f),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_xray),
                            contentDescription = null,
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "Check wallet",
                            color = VigilPalette.InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
private fun BorderlessCameraQrPreview(
    isActive: Boolean,
    torchEnabled: Boolean,
    onQrDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnQr by rememberUpdatedState(onQrDetected)
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    var lastScanMs by remember { mutableStateOf(0L) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching { boundCamera?.cameraControl?.enableTorch(torchEnabled) }
    }

    DisposableEffect(isActive, lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        val listener = Runnable {
            runCatching {
                val p = providerFuture.get()
                provider = p
                p.unbindAll()
                if (!isActive) {
                    boundCamera = null
                    return@runCatching
                }
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(960, 720))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null) {
                        val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        scanner.process(img)
                            .addOnSuccessListener { barcodes ->
                                val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                val now = System.currentTimeMillis()
                                if (!raw.isNullOrBlank() && now - lastScanMs > 1800L) {
                                    lastScanMs = now
                                    currentOnQr(raw)
                                }
                            }
                            .addOnCompleteListener { imageProxy.close() }
                    } else {
                        imageProxy.close()
                    }
                }
                boundCamera = p.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(ctx))
        onDispose {
            runCatching { provider?.unbindAll() }
            boundCamera = null
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}
