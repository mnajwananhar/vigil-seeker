package com.vigilseeker.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.components.TokenAuditSheet
import com.vigilseeker.app.ui.components.VigilBottomBar
import com.vigilseeker.app.ui.components.VigilGlassBackdrop
import com.vigilseeker.app.ui.screens.GuardsScreen
import com.vigilseeker.app.ui.screens.PortfolioScreen
import com.vigilseeker.app.ui.screens.RadarScreen
import com.vigilseeker.app.ui.screens.SeekerScreen
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts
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
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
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

        setContent {
            VigilTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                // Full-bleed atmospheric glass backdrop with floating translucent dock
                Box(modifier = Modifier.fillMaxSize()) {
                    VigilGlassBackdrop()

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding(),
                    ) {
                        when (state.activeTab) {
                            VigilTab.RADAR -> RadarScreen(
                                state = state,
                                onSearchChange = viewModel::updateSearchQuery,
                                onSearchSubmit = viewModel::submitSearch,
                                onFilterSelect = viewModel::setRiskFilter,
                                onRefresh = { viewModel.refreshRadar(fromShake = false) },
                                onSelectPool = viewModel::openPoolDetail,
                                onQuickAuditMint = viewModel::openTokenAudit,
                            )

                            VigilTab.PORTFOLIO -> PortfolioScreen(
                                state = state,
                                onConnect = { viewModel.connectWallet(this@MainActivity) },
                                onDisconnect = viewModel::disconnectWallet,
                                onRefreshWallet = { viewModel.refreshWalletState() },
                                onRequestAirdrop = viewModel::requestDevnetAirdrop,
                                onSignPortfolioAttestation = {
                                    val top = state.pools.firstOrNull()
                                    viewModel.signRiskMessage(
                                        host = this@MainActivity,
                                        tokenSymbol = top?.symbol ?: "SOL",
                                        riskScore = top?.riskScore ?: 0,
                                        riskLevel = top?.riskLevel ?: RiskLevel.LOW,
                                    )
                                },
                                onStampOnChainMemo = {
                                    val top = state.pools.firstOrNull()
                                    viewModel.stampOnChainMemo(
                                        host = this@MainActivity,
                                        tokenSymbol = top?.symbol ?: "SOL",
                                        riskScore = top?.riskScore ?: 0,
                                        riskLevel = top?.riskLevel ?: RiskLevel.LOW,
                                    )
                                },
                                onXrayAddressChange = viewModel::updateXrayInput,
                                onRunXray = viewModel::scanWalletXray,
                                onInspectHoldingMint = viewModel::openTokenAudit,
                            )

                            VigilTab.GUARDS -> GuardsScreen(
                                state = state,
                                onAddAlert = viewModel::addGuardAlert,
                                onToggleAlert = viewModel::toggleGuardAlert,
                                onDeleteAlert = viewModel::deleteGuardAlert,
                                onTestNotification = viewModel::testGuardNotification,
                            )

                            VigilTab.SEEKER -> SeekerScreen(
                                state = state,
                                onToggleSeekerPreview = viewModel::toggleSeekerPreview,
                                onSaveProxyUrl = viewModel::updateProxyUrl,
                                onRecheckSgt = { viewModel.refreshWalletState() },
                                onPinWidget = viewModel::requestPinHomeWidget,
                            )
                        }
                    }

                    // Sleek 1-line floating confirmation pill cleanly above the floating glass dock
                    state.statusBanner?.let { banner ->
                        Surface(
                            color = VigilColors.InkButton.copy(alpha = 0.94f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                            shadowElevation = 10.dp,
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
                                    tint = Color(0xFF4ADE80),
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = banner,
                                    color = Color.White,
                                    fontFamily = VigilFonts.Sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Floating Liquid-Glass Bottom Navigation Dock
                    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                        VigilBottomBar(
                            activeTab = state.activeTab,
                            onSelect = viewModel::selectTab,
                            activeAlertsCount = state.alerts.count { it.active },
                        )
                    }

                    if (state.selectedPool != null || state.tokenAudit != null || state.isAuditingToken || state.auditError != null) {
                        TokenAuditSheet(
                            pool = state.selectedPool,
                            audit = state.tokenAudit,
                            activeTimeframe = state.auditTimeframe,
                            isLoading = state.isAuditingToken,
                            error = state.auditError,
                            isWalletConnected = state.walletAddress != null,
                            onDismiss = viewModel::dismissAuditSheet,
                            onSelectTimeframe = viewModel::switchAuditTimeframe,
                            onArmGuard = viewModel::addGuardAlert,
                            onSignAttestation = { sym, score, lvl ->
                                viewModel.signRiskMessage(this@MainActivity, sym, score, lvl)
                            },
                            onStampOnChain = { sym, score, lvl ->
                                viewModel.stampOnChainMemo(this@MainActivity, sym, score, lvl)
                            },
                        )
                    }
                }

                SeekerConnectDialogs(viewModel.dialogs)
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
