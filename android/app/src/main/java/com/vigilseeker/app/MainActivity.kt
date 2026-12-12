package com.vigilseeker.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.components.BuyTokenSheet
import com.vigilseeker.app.ui.components.SettingsSheet
import com.vigilseeker.app.ui.components.TokenDossierSheet
import com.vigilseeker.app.ui.components.VigilBottomDock
import com.vigilseeker.app.ui.components.VigilCanvasBackdrop
import com.vigilseeker.app.ui.screens.AlertsScreen
import com.vigilseeker.app.ui.screens.PulseScreen
import com.vigilseeker.app.ui.screens.ScanPayScreen
import com.vigilseeker.app.ui.screens.VaultScreen
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilTheme
import com.vigilseeker.app.util.ShakeDetector

class MainActivity : ComponentActivity() {

    private val viewModel: VigilViewModel by viewModels()
    private lateinit var shakeDetector: ShakeDetector

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* handled gracefully in NotificationHelper */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        shakeDetector = ShakeDetector(this) {
            runOnUiThread { viewModel.refreshRadar(fromShake = true) }
        }

        handleIncomingIntent(intent)

        setContent {
            VigilTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                Box(modifier = Modifier.fillMaxSize()) {
                    VigilCanvasBackdrop()

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .clipToBounds(),
                    ) {
                        when (state.activeTab) {
                            VigilTab.PULSE -> PulseScreen(
                                state = state,
                                onOpenScanTab = { viewModel.selectTab(VigilTab.SCAN) },
                                onOpenVaultTab = { viewModel.selectTab(VigilTab.VAULT) },
                                onOpenSettings = viewModel::openSettingsSheet,
                                onSearchChange = viewModel::updateSearchQuery,
                                onSearchSubmit = viewModel::submitSearch,
                                onSelectFeedTab = viewModel::selectFeedTab,
                                onFilterSelect = viewModel::setRiskFilter,
                                onRefresh = { viewModel.refreshRadar(fromShake = false) },
                                onSelectPool = viewModel::openPoolDetail,
                                onQuickAuditMint = viewModel::openTokenAudit,
                                onInspectStock = viewModel::inspectStockSymbol,
                            )

                            VigilTab.SCAN -> ScanPayScreen(
                                state = state,
                                isScannerActive = state.selectedPool == null &&
                                    state.tokenAudit == null &&
                                    !state.isAuditingToken &&
                                    state.auditError == null &&
                                    !state.showBuySheet &&
                                    !state.showSettingsSheet,
                                onScannedText = viewModel::handleScannedInput,
                                onExecutePayment = { recipient, solAmt, memo ->
                                    viewModel.executeSolanaPayment(
                                        host = this@MainActivity,
                                        recipientAddress = recipient,
                                        solAmount = solAmt,
                                        memoNote = memo,
                                    )
                                },
                                onClearPayDraft = viewModel::clearPaymentDraft,
                                onOpenVault = { viewModel.selectTab(VigilTab.VAULT) },
                            )

                            VigilTab.ALERTS -> AlertsScreen(
                                state = state,
                                onAddAlert = viewModel::addGuardAlert,
                                onToggleAlert = viewModel::toggleGuardAlert,
                                onDeleteAlert = viewModel::deleteGuardAlert,
                                onTestNotification = viewModel::testGuardNotification,
                                onRunCheckNow = viewModel::runAlertsCheckNow,
                            )

                            VigilTab.VAULT -> VaultScreen(
                                state = state,
                                onOpenSettings = viewModel::openSettingsSheet,
                                onOpenScanPay = { viewModel.selectTab(VigilTab.SCAN) },
                                onConnect = { viewModel.connectWallet(this@MainActivity) },
                                onRefreshWallet = { viewModel.refreshWalletState() },
                                onSignPortfolioAttestation = {
                                    val top = state.pools.firstOrNull()
                                    viewModel.signRiskMessage(
                                        host = this@MainActivity,
                                        tokenSymbol = top?.symbol ?: "SOL",
                                        riskScore = top?.riskScore ?: 0,
                                        riskLevel = top?.riskLevel ?: RiskLevel.LOW,
                                    )
                                },
                                onPinWidget = viewModel::requestPinHomeWidget,
                                onXrayAddressChange = viewModel::updateXrayInput,
                                onRunXray = viewModel::scanWalletXray,
                                onInspectHoldingMint = viewModel::openTokenAudit,
                            )
                        }
                    }

                    // Transient single-line status toast above the floating dock
                    state.statusBanner?.let { banner ->
                        Surface(
                            color = VigilPalette.SurfaceElevated.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(VigilRadius.sm),
                            border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                            shadowElevation = 12.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp)
                                .padding(bottom = 86.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check_circle),
                                    contentDescription = null,
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = banner,
                                    color = VigilPalette.InkPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Floating Obsidian Navigation Dock
                    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                        VigilBottomDock(
                            activeTab = state.activeTab,
                            onSelect = viewModel::selectTab,
                            activeAlertsCount = state.alerts.count { it.active },
                        )
                    }

                    // Full-Bleed Deep Token Dossier
                    if (state.selectedPool != null || state.tokenAudit != null || state.isAuditingToken || state.auditError != null) {
                        TokenDossierSheet(
                            pool = state.selectedPool,
                            audit = state.tokenAudit,
                            activeAddress = state.activeAuditMint,
                            activeTimeframe = state.auditTimeframe,
                            isLoading = state.isAuditingToken,
                            error = state.auditError,
                            detectedAsWallet = state.auditDetectedWallet,
                            openedFromScan = state.auditOpenedFromScan,
                            onDismiss = viewModel::dismissAuditSheet,
                            onSelectTimeframe = viewModel::switchAuditTimeframe,
                            onOpenBuySheet = viewModel::openBuySheet,
                            onArmGuard = viewModel::addGuardAlert,
                            onSignAttestation = { sym, score, lvl ->
                                viewModel.signRiskMessage(this@MainActivity, sym, score, lvl)
                            },
                            onCheckAsWallet = viewModel::openScannedAddressInWalletCheck,
                            onSendSolToAddress = viewModel::openScannedAddressInPay,
                        )
                    }

                    // In-App Jupiter Swap / MWA Buy Modal Sheet
                    if (state.showBuySheet) {
                        BuyTokenSheet(
                            state = state,
                            onDismiss = viewModel::dismissBuySheet,
                            onAmountChange = viewModel::updateBuySolAmount,
                            onConfirmBuy = { viewModel.executeInAppBuy(this@MainActivity) },
                        )
                    }

                    // Settings Modal (behind top-right gear icon)
                    if (state.showSettingsSheet) {
                        SettingsSheet(
                            state = state,
                            onDismiss = viewModel::dismissSettingsSheet,
                            onSelectCluster = viewModel::setSolanaCluster,
                            onPinWidget = viewModel::requestPinHomeWidget,
                            onRequestDevnetAirdrop = viewModel::requestDevnetAirdrop,
                            onDisconnectWallet = {
                                viewModel.disconnectWallet()
                                viewModel.dismissSettingsSheet()
                            },
                        )
                    }
                }

                SeekerConnectDialogs(viewModel.dialogs, darkTheme = true)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val dataUri = intent.dataString
        if (!dataUri.isNullOrBlank() && dataUri.lowercase().startsWith("solana:")) {
            viewModel.handleScannedInput(dataUri)
            return
        }
        if (intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED) {
            @Suppress("DEPRECATION")
            val rawMsgs = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
            val firstMsg = rawMsgs?.firstOrNull() as? NdefMessage
            val firstRecord = firstMsg?.records?.firstOrNull()
            val payload = firstRecord?.toUri()?.toString()
            if (!payload.isNullOrBlank()) {
                viewModel.handleScannedInput(payload)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        shakeDetector.start()
    }

    override fun onPause() {
        shakeDetector.stop()
        super.onPause()
    }
}
