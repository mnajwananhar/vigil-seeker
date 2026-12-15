package com.vigilseeker.app.ui.screens

import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vigilseeker.app.R
import com.vigilseeker.app.data.AppSecurityStore
import com.vigilseeker.app.data.PinSetupMode
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAmbientSurface
import com.vigilseeker.app.ui.components.VigilSubScreenHeader
import com.vigilseeker.app.ui.components.rememberShakeOffset
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object BiometricAuthHelper {
    private const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun isBiometricAvailable(context: Context): Boolean =
        runCatching {
            BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) ==
                BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String = "Use PIN",
        onSuccess: () -> Unit,
        onError: (String?) -> Unit = {},
        onDismissed: () -> Unit = {},
    ) {
        if (!isBiometricAvailable(activity)) {
            onError("Biometric sensor unavailable on this device")
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) {
                        onDismissed()
                    } else {
                        onError(errString.toString())
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(AUTHENTICATORS)
            .setNegativeButtonText(negativeButtonText)
            .build()
        runCatching { prompt.authenticate(info) }.onFailure { onError(it.message) }
    }
}

/**
 * Full-screen Warm Matte Carbon App Lock curtain (6-digit PIN + Biometric unlock).
 */
@Composable
fun AppLockScreen(
    activity: FragmentActivity,
    biometricEnabled: Boolean,
    initialLockoutRemainingMs: Long,
    getLockoutRemainingMs: (() -> Long)? = null,
    onVerifyPin: (String) -> AppSecurityStore.PinVerifyResult,
    onBiometricUnlocked: () -> Unit,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var canBiometric by remember(ctx, biometricEnabled) {
        mutableStateOf(biometricEnabled && BiometricAuthHelper.isBiometricAvailable(ctx))
    }
    var autoBiometricPrompted by remember { mutableStateOf(false) }

    var pinBuffer by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var errorFlash by remember { mutableStateOf(false) }
    var shakeCount by remember { mutableIntStateOf(0) }
    var lockoutDeadlineMs by remember(initialLockoutRemainingMs) {
        mutableLongStateOf(
            if (initialLockoutRemainingMs > 0L) SystemClock.elapsedRealtime() + initialLockoutRemainingMs else 0L,
        )
    }
    var lockoutRemainingMs by remember {
        mutableLongStateOf(initialLockoutRemainingMs.coerceAtLeast(0L))
    }

    fun syncLockoutNow() {
        val fresh = getLockoutRemainingMs?.invoke()?.coerceAtLeast(0L)
            ?: (lockoutDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        lockoutRemainingMs = fresh
        if (fresh == 0L) {
            lockoutDeadlineMs = 0L
            errorMessage = null
            errorFlash = false
        }
    }

    DisposableEffect(lifecycleOwner, biometricEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canBiometric = biometricEnabled && BiometricAuthHelper.isBiometricAvailable(ctx)
                syncLockoutNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Intercept system back button so lock screen cannot be dismissed without authenticating
    BackHandler(enabled = true) {
        activity.moveTaskToBack(true)
    }

    // Wall-clock lockout countdown (survives app suspension without drifting)
    LaunchedEffect(lockoutRemainingMs > 0L, lockoutDeadlineMs) {
        while (lockoutRemainingMs > 0L) {
            delay(500L)
            syncLockoutNow()
        }
    }

    fun triggerBiometricPrompt() {
        if (!canBiometric || lockoutRemainingMs > 0L) return
        BiometricAuthHelper.authenticate(
            activity = activity,
            title = "Unlock VIGIL",
            subtitle = "Verify fingerprint or face to access your wallet and alerts",
            negativeButtonText = "Enter PIN",
            onSuccess = {
                HapticEngine.pulseConfirm(ctx)
                onBiometricUnlocked()
            },
        )
    }

    // Trigger BiometricPrompt strictly once the Activity is RESUMED (never while STARTED behind lockscreen)
    LaunchedEffect(lifecycleOwner, canBiometric) {
        if (!canBiometric) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!autoBiometricPrompted && lockoutRemainingMs <= 0L) {
                autoBiometricPrompted = true
                delay(150L)
                triggerBiometricPrompt()
            }
        }
    }

    LaunchedEffect(pinBuffer) {
        if (pinBuffer.length == 6 && lockoutRemainingMs <= 0L) {
            delay(110L)
            val candidate = pinBuffer
            when (val res = withContext(Dispatchers.Default) { onVerifyPin(candidate) }) {
                is AppSecurityStore.PinVerifyResult.Success -> {
                    HapticEngine.pulseConfirm(ctx)
                    pinBuffer = ""
                    errorMessage = null
                }
                is AppSecurityStore.PinVerifyResult.InvalidPin -> {
                    HapticEngine.pulseError(ctx)
                    errorFlash = true
                    shakeCount++
                    errorMessage = "Incorrect PIN (${res.attemptsRemaining} ${if (res.attemptsRemaining == 1) "attempt" else "attempts"} left)"
                    delay(220L)
                    pinBuffer = ""
                    errorFlash = false
                }
                is AppSecurityStore.PinVerifyResult.LockedOut -> {
                    HapticEngine.pulseError(ctx)
                    errorFlash = true
                    shakeCount++
                    lockoutDeadlineMs = SystemClock.elapsedRealtime() + res.remainingMs
                    lockoutRemainingMs = res.remainingMs
                    pinBuffer = ""
                    delay(220L)
                    errorFlash = false
                }
            }
        }
    }

    val isLockedOut = lockoutRemainingMs > 0L
    val secondsLeft = ((lockoutRemainingMs + 999L) / 1000L).coerceAtLeast(1L)
    val subtitleText = when {
        isLockedOut -> "Too many attempts. Try again in ${secondsLeft}s"
        errorMessage != null -> errorMessage!!
        canBiometric -> "Enter your 6-digit PIN or use biometrics"
        else -> "Enter your 6-digit PIN"
    }
    val subtitleColor = if (isLockedOut || errorMessage != null) {
        VigilPalette.Danger
    } else {
        VigilPalette.InkSecondary
    }

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(12.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                VexMascot(
                    mood = if (errorFlash || isLockedOut) VexMood.ALERT else VexMood.CALM,
                    size = 84.dp,
                )

                Text(
                    text = "VIGIL Locked",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                )

                Text(
                    text = subtitleText,
                    color = subtitleColor,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )

                Spacer(Modifier.height(10.dp))

                VigilPinDotsIndicator(
                    enteredCount = pinBuffer.length,
                    isError = errorFlash,
                    shakeTrigger = shakeCount,
                )
            }

            VigilSecurityPinPad(
                enabled = !isLockedOut && pinBuffer.length < 6,
                showBiometricKey = canBiometric && !isLockedOut,
                onDigit = { digit ->
                    if (!isLockedOut && pinBuffer.length < 6) {
                        errorMessage = null
                        pinBuffer += digit
                    }
                },
                onBackspace = {
                    if (pinBuffer.isNotEmpty()) {
                        pinBuffer = pinBuffer.dropLast(1)
                    }
                },
                onBiometric = ::triggerBiometricPrompt,
            )
        }
    }
}

/**
 * Full-screen multi-step PIN configuration (`CREATE`, `CHANGE`, `DISABLE`).
 */
@Composable
fun PinSetupScreen(
    activity: FragmentActivity,
    mode: PinSetupMode,
    canUseBiometricUnlockForDisable: Boolean,
    initialLockoutRemainingMs: Long = 0L,
    getLockoutRemainingMs: (() -> Long)? = null,
    onVerifyCurrentPin: (String) -> AppSecurityStore.PinVerifyResult,
    onCommitNewPin: (newPin: String, enableBiometric: Boolean) -> Unit,
    onConfirmDisablePin: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var biometricSupported by remember(ctx) {
        mutableStateOf(BiometricAuthHelper.isBiometricAvailable(ctx))
    }

    // Stage 0 = Verify current PIN (for CHANGE / DISABLE), Stage 1 = Enter new PIN, Stage 2 = Confirm new PIN
    var step by remember(mode) {
        mutableIntStateOf(if (mode == PinSetupMode.CREATE) 1 else 0)
    }
    var draftNewPin by remember { mutableStateOf("") }
    var pinBuffer by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var errorFlash by remember { mutableStateOf(false) }
    var shakeCount by remember { mutableIntStateOf(0) }
    var lockoutDeadlineMs by remember(initialLockoutRemainingMs) {
        mutableLongStateOf(
            if (initialLockoutRemainingMs > 0L) SystemClock.elapsedRealtime() + initialLockoutRemainingMs else 0L,
        )
    }
    var lockoutRemainingMs by remember { mutableLongStateOf(initialLockoutRemainingMs.coerceAtLeast(0L)) }

    fun syncLockoutNow() {
        val fresh = getLockoutRemainingMs?.invoke()?.coerceAtLeast(0L)
            ?: (lockoutDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        lockoutRemainingMs = fresh
        if (fresh == 0L) {
            lockoutDeadlineMs = 0L
            errorMessage = null
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                biometricSupported = BiometricAuthHelper.isBiometricAvailable(ctx)
                syncLockoutNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lockoutRemainingMs > 0L, lockoutDeadlineMs) {
        while (lockoutRemainingMs > 0L) {
            delay(500L)
            syncLockoutNow()
        }
    }

    LaunchedEffect(pinBuffer, step) {
        if (pinBuffer.length == 6 && lockoutRemainingMs <= 0L) {
            delay(110L)
            val candidate = pinBuffer
            when (step) {
                0 -> {
                    when (val res = withContext(Dispatchers.Default) { onVerifyCurrentPin(candidate) }) {
                        is AppSecurityStore.PinVerifyResult.Success -> {
                            HapticEngine.pulseConfirm(ctx)
                            pinBuffer = ""
                            errorMessage = null
                            if (mode == PinSetupMode.DISABLE) {
                                onConfirmDisablePin()
                            } else {
                                step = 1
                            }
                        }
                        is AppSecurityStore.PinVerifyResult.InvalidPin -> {
                            HapticEngine.pulseError(ctx)
                            errorFlash = true
                            shakeCount++
                            errorMessage = "Incorrect current PIN (${res.attemptsRemaining} left)"
                            delay(220L)
                            pinBuffer = ""
                            errorFlash = false
                        }
                        is AppSecurityStore.PinVerifyResult.LockedOut -> {
                            HapticEngine.pulseError(ctx)
                            errorFlash = true
                            shakeCount++
                            lockoutDeadlineMs = SystemClock.elapsedRealtime() + res.remainingMs
                            lockoutRemainingMs = res.remainingMs
                            pinBuffer = ""
                            delay(220L)
                            errorFlash = false
                        }
                    }
                }
                1 -> {
                    HapticEngine.pulseTick(ctx)
                    draftNewPin = pinBuffer
                    pinBuffer = ""
                    errorMessage = null
                    step = 2
                }
                2 -> {
                    if (pinBuffer == draftNewPin) {
                        val confirmed = pinBuffer
                        pinBuffer = ""
                        if (biometricSupported && mode == PinSetupMode.CREATE) {
                            BiometricAuthHelper.authenticate(
                                activity = activity,
                                title = "Enable biometric unlock?",
                                subtitle = "Use your fingerprint or face in addition to your 6-digit PIN",
                                negativeButtonText = "Use PIN only",
                                onSuccess = {
                                    HapticEngine.pulseConfirm(ctx)
                                    onCommitNewPin(confirmed, true)
                                },
                                onError = {
                                    HapticEngine.pulseConfirm(ctx)
                                    onCommitNewPin(confirmed, false)
                                },
                                onDismissed = {
                                    HapticEngine.pulseConfirm(ctx)
                                    onCommitNewPin(confirmed, false)
                                },
                            )
                        } else {
                            HapticEngine.pulseConfirm(ctx)
                            onCommitNewPin(confirmed, false)
                        }
                    } else {
                        HapticEngine.pulseError(ctx)
                        errorFlash = true
                        shakeCount++
                        errorMessage = "PINs did not match. Try confirming again."
                        delay(220L)
                        pinBuffer = ""
                        errorFlash = false
                    }
                }
            }
        }
    }

    val headerTitle = when (mode) {
        PinSetupMode.CREATE -> "Set up App Lock"
        PinSetupMode.CHANGE -> "Change PIN"
        PinSetupMode.DISABLE -> "Turn off App Lock"
    }
    val stepHeadline = when (step) {
        0 -> if (mode == PinSetupMode.DISABLE) "Verify current PIN" else "Enter current PIN"
        1 -> if (mode == PinSetupMode.CHANGE) "Create new 6-digit PIN" else "Create a 6-digit PIN"
        else -> "Confirm your 6-digit PIN"
    }
    val isLockedOut = lockoutRemainingMs > 0L
    val secondsLeft = ((lockoutRemainingMs + 999L) / 1000L).coerceAtLeast(1L)
    val stepSubtitle = when {
        isLockedOut -> "Too many attempts. Wait ${secondsLeft}s"
        errorMessage != null -> errorMessage!!
        step == 0 -> "Confirm it is you before changing security settings"
        step == 1 -> "Protects your wallet balances, alerts, and transactions on this device"
        else -> "Re-enter the exact same 6 digits to lock it in"
    }

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            VigilSubScreenHeader(
                title = headerTitle,
                subtitle = if (mode != PinSetupMode.DISABLE) {
                    val totalSteps = if (mode == PinSetupMode.CHANGE) 3 else 2
                    val currentStepNum = if (mode == PinSetupMode.CHANGE) step + 1 else step
                    "Step $currentStepNum of $totalSteps"
                } else {
                    "Authentication required"
                },
                onBack = {
                    if (step == 2) {
                        step = 1
                        pinBuffer = ""
                        draftNewPin = ""
                        errorMessage = null
                    } else {
                        onBack()
                    }
                },
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = VigilPalette.VoltContainer,
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_lock),
                            contentDescription = null,
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                Text(
                    text = stepHeadline,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 23.sp,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = stepSubtitle,
                    color = if (isLockedOut || errorMessage != null) VigilPalette.Danger else VigilPalette.InkSecondary,
                    fontSize = 13.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 19.sp,
                )

                Spacer(Modifier.height(10.dp))

                VigilPinDotsIndicator(
                    enteredCount = pinBuffer.length,
                    isError = errorFlash,
                    shakeTrigger = shakeCount,
                )
            }

            val allowBiometricVerify = step == 0 &&
                mode == PinSetupMode.DISABLE &&
                canUseBiometricUnlockForDisable &&
                biometricSupported &&
                !isLockedOut

            Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                VigilSecurityPinPad(
                    enabled = !isLockedOut && pinBuffer.length < 6,
                    showBiometricKey = allowBiometricVerify,
                    onDigit = { digit ->
                        if (!isLockedOut && pinBuffer.length < 6) {
                            errorMessage = null
                            pinBuffer += digit
                        }
                    },
                    onBackspace = {
                        if (pinBuffer.isNotEmpty()) pinBuffer = pinBuffer.dropLast(1)
                    },
                    onBiometric = {
                        BiometricAuthHelper.authenticate(
                            activity = activity,
                            title = "Turn off App Lock",
                            subtitle = "Verify biometrics to disable App Lock",
                            negativeButtonText = "Use PIN",
                            onSuccess = {
                                HapticEngine.pulseConfirm(ctx)
                                onConfirmDisablePin()
                            },
                        )
                    },
                )
            }
        }
    }
}

/**
 * Pre-transaction authentication challenge overlay before signing swaps, sends, or cleanup transactions.
 */
@Composable
fun TransactionAuthOverlay(
    activity: FragmentActivity,
    actionSummary: String,
    biometricEnabled: Boolean,
    initialLockoutRemainingMs: Long,
    onVerifyPin: (String) -> AppSecurityStore.PinVerifyResult,
    onAuthenticated: () -> Unit,
    onCancel: () -> Unit,
    getLockoutRemainingMs: (() -> Long)? = null,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var canBiometric by remember(ctx, biometricEnabled) {
        mutableStateOf(biometricEnabled && BiometricAuthHelper.isBiometricAvailable(ctx))
    }
    var autoBiometricPrompted by remember { mutableStateOf(false) }
    var pinBuffer by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var errorFlash by remember { mutableStateOf(false) }
    var shakeCount by remember { mutableIntStateOf(0) }
    var lockoutDeadlineMs by remember(initialLockoutRemainingMs) {
        mutableLongStateOf(
            if (initialLockoutRemainingMs > 0L) SystemClock.elapsedRealtime() + initialLockoutRemainingMs else 0L,
        )
    }
    var lockoutRemainingMs by remember {
        mutableLongStateOf(initialLockoutRemainingMs.coerceAtLeast(0L))
    }

    fun syncLockoutNow() {
        val fresh = getLockoutRemainingMs?.invoke()?.coerceAtLeast(0L)
            ?: (lockoutDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        lockoutRemainingMs = fresh
        if (fresh == 0L) {
            lockoutDeadlineMs = 0L
            errorMessage = null
        }
    }

    DisposableEffect(lifecycleOwner, biometricEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canBiometric = biometricEnabled && BiometricAuthHelper.isBiometricAvailable(ctx)
                syncLockoutNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = true) { onCancel() }

    LaunchedEffect(lockoutRemainingMs > 0L, lockoutDeadlineMs) {
        while (lockoutRemainingMs > 0L) {
            delay(500L)
            syncLockoutNow()
        }
    }

    fun triggerBiometric() {
        if (!canBiometric || lockoutRemainingMs > 0L) return
        BiometricAuthHelper.authenticate(
            activity = activity,
            title = "Authorize transaction",
            subtitle = actionSummary,
            negativeButtonText = "Use PIN",
            onSuccess = {
                HapticEngine.pulseConfirm(ctx)
                onAuthenticated()
            },
        )
    }

    LaunchedEffect(lifecycleOwner, canBiometric) {
        if (!canBiometric) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!autoBiometricPrompted && lockoutRemainingMs <= 0L) {
                autoBiometricPrompted = true
                delay(120L)
                triggerBiometric()
            }
        }
    }

    LaunchedEffect(pinBuffer) {
        if (pinBuffer.length == 6 && lockoutRemainingMs <= 0L) {
            delay(100L)
            val candidate = pinBuffer
            when (val res = withContext(Dispatchers.Default) { onVerifyPin(candidate) }) {
                is AppSecurityStore.PinVerifyResult.Success -> {
                    HapticEngine.pulseConfirm(ctx)
                    pinBuffer = ""
                    onAuthenticated()
                }
                is AppSecurityStore.PinVerifyResult.InvalidPin -> {
                    HapticEngine.pulseError(ctx)
                    errorFlash = true
                    shakeCount++
                    errorMessage = "Incorrect PIN (${res.attemptsRemaining} left)"
                    delay(220L)
                    pinBuffer = ""
                    errorFlash = false
                }
                is AppSecurityStore.PinVerifyResult.LockedOut -> {
                    HapticEngine.pulseError(ctx)
                    errorFlash = true
                    shakeCount++
                    lockoutDeadlineMs = SystemClock.elapsedRealtime() + res.remainingMs
                    lockoutRemainingMs = res.remainingMs
                    pinBuffer = ""
                    delay(220L)
                    errorFlash = false
                }
            }
        }
    }

    val isLockedOut = lockoutRemainingMs > 0L
    val secondsLeft = ((lockoutRemainingMs + 999L) / 1000L).coerceAtLeast(1L)

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            VigilSubScreenHeader(
                title = "Confirm transaction",
                subtitle = actionSummary,
                onBack = onCancel,
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = VigilPalette.VoltContainer,
                    modifier = Modifier.size(54.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_shield_check),
                            contentDescription = null,
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Text(
                    text = "Unlock to continue",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                )
                Text(
                    text = when {
                        isLockedOut -> "Too many attempts. Try again in ${secondsLeft}s"
                        errorMessage != null -> errorMessage!!
                        canBiometric -> "Enter your 6-digit PIN or use biometrics"
                        else -> "Enter your 6-digit PIN"
                    },
                    color = if (isLockedOut || errorMessage != null) VigilPalette.Danger else VigilPalette.InkSecondary,
                    fontSize = 13.5.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                VigilPinDotsIndicator(
                    enteredCount = pinBuffer.length,
                    isError = errorFlash,
                    shakeTrigger = shakeCount,
                )
            }

            Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                VigilSecurityPinPad(
                    enabled = !isLockedOut && pinBuffer.length < 6,
                    showBiometricKey = canBiometric && !isLockedOut,
                    onDigit = { digit ->
                        if (!isLockedOut && pinBuffer.length < 6) {
                            errorMessage = null
                            pinBuffer += digit
                        }
                    },
                    onBackspace = {
                        if (pinBuffer.isNotEmpty()) pinBuffer = pinBuffer.dropLast(1)
                    },
                    onBiometric = ::triggerBiometric,
                )
            }
        }
    }
}

@Composable
private fun VigilPinDotsIndicator(
    enteredCount: Int,
    isError: Boolean,
    shakeTrigger: Int,
) {
    val shakeOffset = rememberShakeOffset(shakeTrigger)
    Row(
        modifier = Modifier.offset { shakeOffset },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (idx in 0 until 6) {
            val filled = idx < enteredCount
            val dotScale by animateFloatAsState(
                targetValue = if (filled) 1.22f else 1f,
                animationSpec = spring(dampingRatio = 0.58f, stiffness = 540f),
                label = "pin_dot_scale_$idx",
            )
            val dotColor by animateColorAsState(
                targetValue = when {
                    isError -> VigilPalette.Danger
                    filled -> VigilPalette.Volt
                    else -> VigilPalette.SurfaceHigh
                },
                animationSpec = tween(110),
                label = "pin_dot_color_$idx",
            )
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
    }
}

@Composable
private fun VigilSecurityPinPad(
    enabled: Boolean,
    showBiometricKey: Boolean,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onBiometric: () -> Unit,
) {
    val ctx = LocalContext.current
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("BIO", "0", "DEL"),
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                row.forEach { key ->
                    if (key == "BIO" && !showBiometricKey) {
                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp),
                        )
                    } else {
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val scale by animateFloatAsState(
                            targetValue = if (pressed && enabled) 0.91f else 1f,
                            animationSpec = spring(dampingRatio = 0.75f, stiffness = 620f),
                            label = "pin_key_$key",
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = if (enabled) 1f else 0.42f
                                }
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (pressed) VigilPalette.SurfaceHigh else VigilPalette.SurfaceLow,
                                )
                                .clickable(
                                    enabled = enabled,
                                    interactionSource = interaction,
                                    indication = null,
                                ) {
                                    HapticEngine.pulseTick(ctx)
                                    when (key) {
                                        "BIO" -> onBiometric()
                                        "DEL" -> onBackspace()
                                        else -> onDigit(key)
                                    }
                                },
                        ) {
                            when (key) {
                                "BIO" -> Icon(
                                    painter = painterResource(R.drawable.ic_v_fingerprint),
                                    contentDescription = "Unlock with biometrics",
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(25.dp),
                                )
                                "DEL" -> Icon(
                                    painter = painterResource(R.drawable.ic_v_backspace),
                                    contentDescription = "Delete digit",
                                    tint = VigilPalette.InkPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                                else -> Text(
                                    text = key,
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 26.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
