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
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.vigilseeker.app.R
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilCanvasBackdrop
import com.vigilseeker.app.ui.components.rememberReducedMotion
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.HapticEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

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
    val lifecycleOwner = LocalLifecycleOwner.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var manualInput by remember { mutableStateOf("") }

    LaunchedEffect(isScannerActive) {
        if (!isScannerActive && torchEnabled) {
            torchEnabled = false
        }
    }

    val permPrefs = remember(ctx) {
        ctx.applicationContext.getSharedPreferences("vigil_scan_prefs", Context.MODE_PRIVATE)
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    DisposableEffect(lifecycleOwner, ctx) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    ctx,
                    Manifest.permission.CAMERA,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    var permissionRequestedOnce by remember {
        mutableStateOf(permPrefs.getBoolean("camera_requested_once", false))
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        permissionRequestedOnce = true
        permPrefs.edit().putBoolean("camera_requested_once", true).apply()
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
                onHasFlashUnitChanged = { hasFlashUnit = it },
                onQrDetected = { raw ->
                    HapticEngine.pulseApertureLock(ctx)
                    onScannedText(raw)
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // Warm MoonPay-style Ambient Camera Permission Surface with Living Vex Scan Companion
            Box(modifier = Modifier.fillMaxSize()) {
                VigilCanvasBackdrop()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 32.dp)
                        .padding(top = 72.dp, bottom = 210.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    VexMascot(
                        mood = VexMood.SCAN,
                        size = 110.dp,
                    )
                    Spacer(Modifier.height(14.dp))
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
        }

        // Animated Signal Vermilion Optical Viewfinder + Translucent Scan Veil Sweep
        if (hasCameraPermission) {
            val reducedMotion = rememberReducedMotion()
            val sweepPos = remember { Animatable(0.12f) }
            val sweepDown = remember { Animatable(1f) }
            LaunchedEffect(isScannerActive, reducedMotion) {
                if (!isScannerActive || reducedMotion) {
                    sweepPos.snapTo(0.45f)
                    return@LaunchedEffect
                }
                val ease = CubicBezierEasing(0.35f, 0f, 0.25f, 1f)
                while (isActive) {
                    sweepDown.snapTo(1f)
                    sweepPos.animateTo(0.96f, tween(1350, easing = ease))
                    delay(120L)
                    sweepDown.snapTo(-1f)
                    sweepPos.animateTo(0.04f, tween(1350, easing = ease))
                    delay(120L)
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 86.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Canvas(modifier = Modifier.size(236.dp)) {
                    val w = size.width
                    val h = size.height
                    val arm = 30.dp.toPx()
                    val cr = 14.dp.toPx()
                    val sw = 3.0.dp.toPx()

                    // Translucent Signal Vermilion optical scan sweep veil inside viewfinder
                    if (isScannerActive && !reducedMotion) {
                        clipRect(left = 5.dp.toPx(), top = 5.dp.toPx(), right = w - 5.dp.toPx(), bottom = h - 5.dp.toPx()) {
                            val beamY = h * sweepPos.value
                            val trailH = 56.dp.toPx()
                            val goingDown = sweepDown.value >= 0f
                            val trailTop = if (goingDown) beamY - trailH else beamY
                            val grad = if (goingDown) {
                                listOf(Color.Transparent, VigilPalette.Volt.copy(alpha = 0.24f))
                            } else {
                                listOf(VigilPalette.Volt.copy(alpha = 0.24f), Color.Transparent)
                            }
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = grad,
                                    startY = trailTop,
                                    endY = trailTop + trailH,
                                ),
                                topLeft = Offset(5.dp.toPx(), trailTop),
                                size = ComposeSize(w - 10.dp.toPx(), trailH),
                            )
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        VigilPalette.Volt.copy(alpha = 0.92f),
                                        Color.Transparent,
                                    ),
                                ),
                                start = Offset(10.dp.toPx(), beamY),
                                end = Offset(w - 10.dp.toPx(), beamY),
                                strokeWidth = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    // Rounded Signal Vermilion corner viewfinder brackets matching Vex
                    val corners = Path().apply {
                        moveTo(0f, arm)
                        lineTo(0f, cr)
                        quadraticTo(0f, 0f, cr, 0f)
                        lineTo(arm, 0f)

                        moveTo(w - arm, 0f)
                        lineTo(w - cr, 0f)
                        quadraticTo(w, 0f, w, cr)
                        lineTo(w, arm)

                        moveTo(w, h - arm)
                        lineTo(w, h - cr)
                        quadraticTo(w, h, w - cr, h)
                        lineTo(w - arm, h)

                        moveTo(arm, h)
                        lineTo(cr, h)
                        quadraticTo(0f, h, 0f, h - cr)
                        lineTo(0f, h - arm)
                    }
                    drawPath(
                        path = corners,
                        color = VigilPalette.Volt.copy(alpha = 0.95f),
                        style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = VigilPalette.Canvas.copy(alpha = 0.76f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.padding(start = 8.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                    ) {
                        VexMascot(
                            mood = VexMood.SCAN,
                            size = 24.dp,
                            interactive = false,
                            showShadow = false,
                        )
                        Text(
                            text = "Scan a token QR, wallet, Blink, or Solana Pay code",
                            color = VigilPalette.InkPrimary.copy(alpha = 0.94f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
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

            if (hasCameraPermission && hasFlashUnit) {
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
                            tint = if (torchEnabled) VigilPalette.Volt else VigilPalette.InkPrimary,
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
                .then(
                    if (isImeVisible) {
                        Modifier.imePadding().padding(bottom = 12.dp)
                    } else {
                        Modifier.navigationBarsPadding().padding(bottom = 92.dp)
                    },
                )
                .padding(horizontal = 16.dp),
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
                                text = "Paste CA, Blink / dApp URL, or .skr",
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
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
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
    onHasFlashUnitChanged: (Boolean) -> Unit,
    onQrDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnQr by rememberUpdatedState(onQrDetected)
    val currentOnHasFlash by rememberUpdatedState(onHasFlashUnitChanged)
    val currentIsActive by rememberUpdatedState(isActive)
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        val opts = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(opts)
    }
    val lastScanMs = remember { AtomicLong(0L) }
    val scannerClosed = remember { AtomicBoolean(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    // Tap-to-focus on physical phone cameras (essential when scanning dense Solana Pay QRs off another screen)
    DisposableEffect(previewView, boundCamera) {
        val cam = boundCamera
        previewView.setOnTouchListener { view, event ->
            if (event.action == MotionEvent.ACTION_UP && cam != null) {
                runCatching {
                    val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                    val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                        .setAutoCancelDuration(3, TimeUnit.SECONDS)
                        .build()
                    cam.cameraControl.startFocusAndMetering(action)
                }
                view.performClick()
            }
            true
        }
        onDispose { previewView.setOnTouchListener(null) }
    }

    DisposableEffect(Unit) {
        onDispose {
            scannerClosed.set(true)
            // Queue scanner.close() behind any in-flight ImageAnalysis frame on the same single-thread executor
            runCatching {
                executor.execute { runCatching { scanner.close() } }
                executor.shutdown()
            }.onFailure {
                runCatching { scanner.close() }
                runCatching { executor.shutdown() }
            }
        }
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        val cam = boundCamera
        if (cam != null && cam.cameraInfo.hasFlashUnit()) {
            runCatching { cam.cameraControl.enableTorch(torchEnabled) }
        }
    }

    DisposableEffect(isActive, lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        var activeAnalysis: ImageAnalysis? = null
        val disposed = AtomicBoolean(false)
        val listener = Runnable {
            if (disposed.get()) return@Runnable
            runCatching {
                val p = providerFuture.get()
                if (disposed.get()) return@runCatching
                provider = p
                p.unbindAll()
                if (!isActive) {
                    boundCamera = null
                    return@runCatching
                }
                val selector = when {
                    runCatching { p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false) ->
                        CameraSelector.DEFAULT_BACK_CAMERA
                    runCatching { p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false) ->
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> return@runCatching
                }
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 960),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                activeAnalysis = analysis
                analysis.setAnalyzer(executor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null && !disposed.get() && !scannerClosed.get() && currentIsActive) {
                        try {
                            val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                            scanner.process(img)
                                .addOnSuccessListener { barcodes ->
                                    if (disposed.get() || !currentIsActive) return@addOnSuccessListener
                                    val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                    if (!raw.isNullOrBlank()) {
                                        val now = System.currentTimeMillis()
                                        val prev = lastScanMs.get()
                                        if (now - prev > 1800L && lastScanMs.compareAndSet(prev, now)) {
                                            currentOnQr(raw)
                                        }
                                    }
                                }
                                .addOnCompleteListener { imageProxy.close() }
                        } catch (_: Throwable) {
                            imageProxy.close()
                        }
                    } else {
                        imageProxy.close()
                    }
                }
                val camera = p.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    analysis,
                )
                boundCamera = camera
                currentOnHasFlash(camera.cameraInfo.hasFlashUnit())
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(ctx))
        onDispose {
            disposed.set(true)
            runCatching { activeAnalysis?.clearAnalyzer() }
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { provider?.unbindAll() }
            boundCamera = null
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}
