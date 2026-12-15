package com.vigilseeker.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.BubbleEntityType
import com.vigilseeker.app.data.FullScreenGraphTarget
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale

/**
 * Dedicated Edge-to-Edge Full-Screen Interactive Forensics Studio.
 * Responsively adapts across ALL aspect ratios:
 * - 9:16 Portrait phone: 100% full-bleed canvas + compact floating Top HUD + right zoom stack + dismissible Bottom Sheet
 * - 1:1 Square / foldable: 63% live canvas + 37% pinned scrollable Forensic Inspector side panel
 * - 4:3 Tablet & 16:9 Landscape / Widescreen: 69% live canvas + 31% pinned scrollable Forensic Inspector side panel
 */
@Composable
fun VigilFullScreenGraphStudio(
    target: FullScreenGraphTarget,
    state: VigilUiState,
    isAddressWatched: (String) -> Boolean,
    onDismiss: () -> Unit,
    onLoadWalletFlow: (address: String, network: String, force: Boolean) -> Unit,
    onExpandWalletNode: (rootAddress: String, nodeAddress: String, network: String) -> Unit,
    onSwitchToWalletFlow: (address: String, network: String, title: String?) -> Unit,
    onLoadTokenCluster: (mint: String, force: Boolean) -> Unit,
    onWatchWallet: (address: String, label: String?) -> Unit,
) {
    val ctx = LocalContext.current
    var zoomTrigger by remember(target) { mutableIntStateOf(0) }
    var zoomStep by remember(target) { mutableFloatStateOf(1f) }
    var fitTrigger by remember(target) { mutableIntStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090807))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        when (target) {
            is FullScreenGraphTarget.WalletFlow -> {
                val net = if (target.network.equals("devnet", ignoreCase = true)) "devnet" else "mainnet"
                val key = "$net:${target.address}"
                val flowMap = state.walletFlowMaps[key]
                val isLoading = key in state.loadingWalletFlowKeys
                val errorMsg = state.walletFlowErrors[key]

                var hideDexNodes by remember(key) { mutableStateOf(false) }
                var selectedNodeId by remember(key, flowMap?.fetchedAtMs) {
                    mutableStateOf<String?>(null)
                }

                LaunchedEffect(target.address, net) {
                    onLoadWalletFlow(target.address, net, false)
                }

                val selectedNode = flowMap?.nodes?.firstOrNull { it.id == selectedNodeId }
                val isExpandingSelected = selectedNode != null && "$net:${selectedNode.address}" in state.expandingWalletFlowNodes
                val titleText = target.title?.takeIf { it.isNotBlank() }
                    ?: flowMap?.nodes?.firstOrNull { it.hop == 0 }?.label
                    ?: PriceFormatter.shortAddress(target.address, 5, 4)

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val aspect = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
                    val useSplitWorkspace = maxWidth >= 560.dp && aspect >= 0.86f
                    val sidePanelWidth = (maxWidth * if (aspect >= 1.35f) 0.34f else 0.38f).coerceIn(276.dp, 368.dp)
                    val isCompactSquare = !useSplitWorkspace && maxHeight < 540.dp

                    if (useSplitWorkspace) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            // Left: Full-Height Interactive Luminous Canvas
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            ) {
                                if (flowMap != null && flowMap.nodes.size > 1) {
                                    WalletFlowInteractiveCanvas(
                                        flowMap = flowMap,
                                        selectedNodeId = selectedNodeId,
                                        displayCurrency = state.displayCurrency,
                                        usdToDisplayRate = state.usdToDisplayRate,
                                        interactiveFullMode = true,
                                        hideDexNodes = hideDexNodes,
                                        onSelectNode = { id ->
                                            if (id != null) HapticEngine.pulseTick(ctx)
                                            selectedNodeId = id
                                        },
                                        externalZoomTrigger = zoomTrigger,
                                        externalZoomStep = zoomStep,
                                        externalFitTrigger = fitTrigger,
                                        safeTop = 64.dp,
                                        safeBottom = 16.dp,
                                        safeLeft = 12.dp,
                                        safeRight = 60.dp,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    StudioStateFallback(
                                        isLoading = isLoading,
                                        error = errorMsg,
                                        emptyText = flowMap?.headline ?: "No recent transfers found",
                                        onRetry = { onLoadWalletFlow(target.address, net, true) },
                                    )
                                }

                                // Floating Top-Left Compact Back & Title HUD
                                StudioFloatingTopBar(
                                    title = titleText,
                                    badge = flowMap?.let { "${it.nodes.size} wallets" } ?: "Wallet Map",
                                    onBack = onDismiss,
                                    trailing = {
                                        StudioFilterPill(
                                            label = if (hideDexNodes) "Wallets only" else "Show DEX",
                                            active = hideDexNodes,
                                            onClick = {
                                                HapticEngine.pulseTick(ctx)
                                                hideDexNodes = !hideDexNodes
                                            },
                                        )
                                    },
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(12.dp),
                                )

                                // Bottom-Right Floating Zoom Controls
                                StudioZoomControls(
                                    onZoomIn = { zoomStep = 1.28f; zoomTrigger++ },
                                    onZoomOut = { zoomStep = 0.78f; zoomTrigger++ },
                                    onFit = { fitTrigger++ },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(14.dp),
                                )
                            }

                            // Crisp Hairline Divider
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(VigilPalette.Hairline),
                            )

                            // Right: Pinned Scrollable Forensic Inspector Rail (zero clipping even on 16:9!)
                            Column(
                                modifier = Modifier
                                    .width(sidePanelWidth)
                                    .fillMaxHeight()
                                    .background(Color(0xFF0E0C0B))
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (flowMap != null) {
                                    WalletFlowSummaryCard(
                                        flowMap = flowMap,
                                        isLoading = isLoading,
                                        displayCurrency = state.displayCurrency,
                                        usdToDisplayRate = state.usdToDisplayRate,
                                    )
                                    WalletFlowLegendRow(wrap = true)

                                    val activeNode = selectedNode ?: flowMap.nodes.firstOrNull { it.isPrimaryFunder } ?: flowMap.nodes.first()
                                    SelectedFlowNodeCard(
                                        node = activeNode,
                                        network = net,
                                        displayCurrency = state.displayCurrency,
                                        usdToDisplayRate = state.usdToDisplayRate,
                                        alreadyWatched = isAddressWatched(activeNode.address),
                                        isExpanding = "$net:${activeNode.address}" in state.expandingWalletFlowNodes,
                                        onCopyAddress = { copyToClipboard(ctx, activeNode.address) },
                                        onExpandInPlace = {
                                            HapticEngine.pulseTick(ctx)
                                            onExpandWalletNode(target.address, activeNode.address, net)
                                        },
                                        onTraceWallet = {
                                            HapticEngine.pulseTick(ctx)
                                            if (activeNode.canTrace && activeNode.address != target.address) {
                                                onSwitchToWalletFlow(activeNode.address, net, activeNode.label)
                                            }
                                        },
                                        onWatchWallet = {
                                            HapticEngine.pulseTick(ctx)
                                            onWatchWallet(
                                                activeNode.address,
                                                if (activeNode.entityType != BubbleEntityType.WALLET) activeNode.label else null,
                                            )
                                        },
                                        onOpenSolscan = { openSolscanAddress(ctx, activeNode.address, net) },
                                    )

                                    Text(
                                        text = "Drag bubbles to move, or tap Trace deeper to follow funds further.",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                    )
                                    GraphScopeDisclaimerCard(text = WALLET_FLOW_SCOPE_NOTE)
                                }
                            }
                        }
                    } else {
                        // 9:16 Portrait Edge-to-Edge Immersive Canvas
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (flowMap != null && flowMap.nodes.size > 1) {
                                WalletFlowInteractiveCanvas(
                                    flowMap = flowMap,
                                    selectedNodeId = selectedNodeId,
                                    displayCurrency = state.displayCurrency,
                                    usdToDisplayRate = state.usdToDisplayRate,
                                    interactiveFullMode = true,
                                    hideDexNodes = hideDexNodes,
                                    onSelectNode = { id ->
                                        if (id != null) HapticEngine.pulseTick(ctx)
                                        selectedNodeId = id
                                    },
                                    externalZoomTrigger = zoomTrigger,
                                    externalZoomStep = zoomStep,
                                    externalFitTrigger = fitTrigger,
                                    safeTop = if (isCompactSquare) 60.dp else 106.dp,
                                    safeBottom = if (isCompactSquare) 78.dp else 112.dp,
                                    safeLeft = 10.dp,
                                    safeRight = 58.dp,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                StudioStateFallback(
                                    isLoading = isLoading,
                                    error = errorMsg,
                                    emptyText = flowMap?.headline ?: "No recent transfers found",
                                    onRetry = { onLoadWalletFlow(target.address, net, true) },
                                )
                            }

                            // Floating Top HUD (compact 2-row header leaving 80%+ canvas unobstructed!)
                            Column(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StudioFloatingTopBar(
                                    title = titleText,
                                    badge = flowMap?.let { "${it.nodes.size} wallets" } ?: "Wallet Map",
                                    onBack = onDismiss,
                                    trailing = {
                                        if (isLoading) {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color(0xD9191614),
                                                border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    CircularProgressIndicator(
                                                        color = VigilPalette.Volt,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                            }
                                        } else if (isCompactSquare && flowMap != null) {
                                            StudioFilterPill(
                                                label = if (hideDexNodes) "Wallets only" else "Hide DEX",
                                                active = hideDexNodes,
                                                onClick = {
                                                    HapticEngine.pulseTick(ctx)
                                                    hideDexNodes = !hideDexNodes
                                                },
                                            )
                                        }
                                    },
                                )

                                if (flowMap != null && !isCompactSquare) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        StudioFilterPill(
                                            label = if (hideDexNodes) "Wallets only" else "Hide DEX",
                                            active = hideDexNodes,
                                            onClick = {
                                                HapticEngine.pulseTick(ctx)
                                                hideDexNodes = !hideDexNodes
                                            },
                                        )
                                        StudioMetricGlassChip("In", PriceFormatter.formatCompactDisplay(flowMap.totalInflowUsd, state.displayCurrency, state.usdToDisplayRate), VigilPalette.Safe)
                                        StudioMetricGlassChip("Out", PriceFormatter.formatCompactDisplay(flowMap.totalOutflowUsd, state.displayCurrency, state.usdToDisplayRate), VigilPalette.Volt)
                                        val maxLayer = (flowMap.nodes.maxOfOrNull { it.hop } ?: 1).coerceAtLeast(1)
                                        val deeperCount = maxOf(flowMap.hop2NodeCount, flowMap.nodes.count { it.hop >= 2 })
                                        if (deeperCount > 0) {
                                            StudioMetricGlassChip("Layer $maxLayer", "+$deeperCount", VigilPalette.Caution)
                                        }
                                        if (flowMap.filteredDustCount > 0) {
                                            StudioMetricGlassChip("Dust hidden", "${flowMap.filteredDustCount}", VigilPalette.InkMuted)
                                        }
                                    }
                                }
                            }

                            // Floating Right Zoom Controls (sits comfortably above bottom inspector)
                            StudioZoomControls(
                                onZoomIn = { zoomStep = 1.28f; zoomTrigger++ },
                                onZoomOut = { zoomStep = 0.78f; zoomTrigger++ },
                                onFit = { fitTrigger++ },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 12.dp),
                            )

                            // Bottom Hint + Honest Scope Disclaimer or Dismissible Selected Sheet
                            if (selectedNode == null && flowMap != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xD9151311),
                                    border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        WalletFlowLegendRow(wrap = false)
                                        if (!isCompactSquare) {
                                            Text(
                                                text = "Drag bubbles to move, tap any wallet to inspect",
                                                color = VigilPalette.InkSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            text = WALLET_FLOW_SCOPE_COMPACT,
                                            color = VigilPalette.InkMuted,
                                            fontSize = 10.sp,
                                            lineHeight = 13.sp,
                                            maxLines = if (isCompactSquare) 1 else 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = selectedNode != null,
                                enter = fadeIn() + slideInVertically { it / 2 },
                                exit = fadeOut() + slideOutVertically { it / 2 },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(12.dp),
                            ) {
                                selectedNode?.let { node ->
                                    SelectedFlowNodeCard(
                                        node = node,
                                        network = net,
                                        displayCurrency = state.displayCurrency,
                                        usdToDisplayRate = state.usdToDisplayRate,
                                        alreadyWatched = isAddressWatched(node.address),
                                        isExpanding = isExpandingSelected,
                                        onCopyAddress = { copyToClipboard(ctx, node.address) },
                                        onExpandInPlace = {
                                            HapticEngine.pulseTick(ctx)
                                            onExpandWalletNode(target.address, node.address, net)
                                        },
                                        onTraceWallet = {
                                            HapticEngine.pulseTick(ctx)
                                            if (node.canTrace && node.address != target.address) {
                                                onSwitchToWalletFlow(node.address, net, node.label)
                                            }
                                        },
                                        onWatchWallet = {
                                            HapticEngine.pulseTick(ctx)
                                            onWatchWallet(
                                                node.address,
                                                if (node.entityType != BubbleEntityType.WALLET) node.label else null,
                                            )
                                        },
                                        onOpenSolscan = { openSolscanAddress(ctx, node.address, net) },
                                        onDismiss = { selectedNodeId = null },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is FullScreenGraphTarget.TokenClusters -> {
                val clusterMap = state.tokenClusterMaps[target.mint]
                val isLoading = target.mint in state.loadingTokenClusterMints
                val errorMsg = state.tokenClusterErrors[target.mint]

                var hideExcluded by remember(target.mint) { mutableStateOf(false) }
                var linkedOnly by remember(target.mint) { mutableStateOf(false) }
                var selectedNodeId by remember(target.mint, clusterMap?.fetchedAtMs) {
                    mutableStateOf<String?>(null)
                }

                LaunchedEffect(target.mint) {
                    onLoadTokenCluster(target.mint, false)
                }

                val selectedNode = clusterMap?.nodes?.firstOrNull { it.id == selectedNodeId }
                val relatedEdge = if (selectedNode != null) {
                    clusterMap.edges.firstOrNull { it.fromId == selectedNode.id || it.toId == selectedNode.id }
                } else null
                val titleText = "${target.symbol.ifBlank { "Token" }} Holders"

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val aspect = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
                    val useSplitWorkspace = maxWidth >= 560.dp && aspect >= 0.86f
                    val sidePanelWidth = (maxWidth * if (aspect >= 1.35f) 0.34f else 0.38f).coerceIn(276.dp, 368.dp)
                    val isCompactSquare = !useSplitWorkspace && maxHeight < 540.dp

                    if (useSplitWorkspace) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            ) {
                                if (clusterMap != null && clusterMap.nodes.isNotEmpty()) {
                                    TokenClusterInteractiveCanvas(
                                        clusterMap = clusterMap,
                                        selectedNodeId = selectedNodeId,
                                        interactiveFullMode = true,
                                        hideExcluded = hideExcluded,
                                        linkedOnly = linkedOnly,
                                        onSelectNode = { id ->
                                            if (id != null) HapticEngine.pulseTick(ctx)
                                            selectedNodeId = id
                                        },
                                        externalZoomTrigger = zoomTrigger,
                                        externalZoomStep = zoomStep,
                                        externalFitTrigger = fitTrigger,
                                        safeTop = 64.dp,
                                        safeBottom = 16.dp,
                                        safeLeft = 12.dp,
                                        safeRight = 60.dp,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    StudioStateFallback(
                                        isLoading = isLoading,
                                        error = errorMsg,
                                        emptyText = "Holder map unavailable",
                                        onRetry = { onLoadTokenCluster(target.mint, true) },
                                    )
                                }

                                StudioFloatingTopBar(
                                    title = titleText,
                                    badge = clusterMap?.let { "Top ${it.nodes.size} holders" } ?: "Holders",
                                    onBack = onDismiss,
                                    trailing = {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StudioFilterPill(
                                                label = if (hideExcluded) "Wallets only" else "Hide LP",
                                                active = hideExcluded,
                                                onClick = {
                                                    HapticEngine.pulseTick(ctx)
                                                    hideExcluded = !hideExcluded
                                                },
                                            )
                                            if ((clusterMap?.linkedClusterCount ?: 0) > 0) {
                                                StudioFilterPill(
                                                    label = "Connected only",
                                                    active = linkedOnly,
                                                    onClick = {
                                                        HapticEngine.pulseTick(ctx)
                                                        linkedOnly = !linkedOnly
                                                    },
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(12.dp),
                                )

                                StudioZoomControls(
                                    onZoomIn = { zoomStep = 1.28f; zoomTrigger++ },
                                    onZoomOut = { zoomStep = 0.78f; zoomTrigger++ },
                                    onFit = { fitTrigger++ },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(14.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(VigilPalette.Hairline),
                            )

                            Column(
                                modifier = Modifier
                                    .width(sidePanelWidth)
                                    .fillMaxHeight()
                                    .background(Color(0xFF0E0C0B))
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (clusterMap != null) {
                                    TokenClusterSummaryCard(
                                        clusterMap = clusterMap,
                                        isLoading = isLoading,
                                        onSelectCluster = { cid ->
                                            HapticEngine.pulseTick(ctx)
                                            clusterMap.nodes.firstOrNull { it.clusterId == cid }?.let { selectedNodeId = it.id }
                                        },
                                    )
                                    TokenClusterLegendRow(wrap = true)
                                    val activeNode = selectedNode
                                        ?: clusterMap.nodes.firstOrNull { it.clusterId != null }
                                        ?: clusterMap.nodes.first()
                                    val activeEdge = clusterMap.edges.firstOrNull {
                                        it.fromId == activeNode.id || it.toId == activeNode.id
                                    }
                                    SelectedClusterNodeCard(
                                        node = activeNode,
                                        evidenceLine = activeEdge?.evidence,
                                        displayCurrency = state.displayCurrency,
                                        usdToDisplayRate = state.usdToDisplayRate,
                                        alreadyWatched = isAddressWatched(activeNode.address),
                                        onCopyAddress = { copyToClipboard(ctx, activeNode.address) },
                                        onTraceWalletFlow = {
                                            HapticEngine.pulseTick(ctx)
                                            onSwitchToWalletFlow(activeNode.address, "mainnet", "#${activeNode.rank} ${activeNode.label}")
                                        },
                                        onWatchWallet = {
                                            HapticEngine.pulseTick(ctx)
                                            onWatchWallet(
                                                activeNode.address,
                                                activeNode.clusterLabel ?: if (activeNode.entityType != BubbleEntityType.WALLET) activeNode.label else null,
                                            )
                                        },
                                    )
                                    Text(
                                        text = "Top ${clusterMap.walletHoldersAnalyzed} non-pool wallets hold ${String.format(Locale.US, "%.1f%%", clusterMap.topHoldersSupplyPct)} supply.",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                    )
                                    GraphScopeDisclaimerCard(text = TOKEN_HOLDER_SCOPE_NOTE)
                                }
                            }
                        }
                    } else {
                        // 9:16 Portrait Edge-to-Edge Immersive Token Holder Bubble Map
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (clusterMap != null && clusterMap.nodes.isNotEmpty()) {
                                TokenClusterInteractiveCanvas(
                                    clusterMap = clusterMap,
                                    selectedNodeId = selectedNodeId,
                                    interactiveFullMode = true,
                                    hideExcluded = hideExcluded,
                                    linkedOnly = linkedOnly,
                                    onSelectNode = { id ->
                                        if (id != null) HapticEngine.pulseTick(ctx)
                                        selectedNodeId = id
                                    },
                                    externalZoomTrigger = zoomTrigger,
                                    externalZoomStep = zoomStep,
                                    externalFitTrigger = fitTrigger,
                                    safeTop = if (isCompactSquare) 60.dp else 106.dp,
                                    safeBottom = if (isCompactSquare) 78.dp else 112.dp,
                                    safeLeft = 10.dp,
                                    safeRight = 58.dp,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                StudioStateFallback(
                                    isLoading = isLoading,
                                    error = errorMsg,
                                    emptyText = "Holder map unavailable",
                                    onRetry = { onLoadTokenCluster(target.mint, true) },
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StudioFloatingTopBar(
                                    title = titleText,
                                    badge = clusterMap?.let { "Top ${it.nodes.size} holders" } ?: "Holders",
                                    onBack = onDismiss,
                                    trailing = {
                                        if (isLoading) {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color(0xD9191614),
                                                border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    CircularProgressIndicator(
                                                        color = VigilPalette.Volt,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                            }
                                        } else if (isCompactSquare && clusterMap != null) {
                                            StudioFilterPill(
                                                label = if (hideExcluded) "Wallets only" else "Hide LP",
                                                active = hideExcluded,
                                                onClick = {
                                                    HapticEngine.pulseTick(ctx)
                                                    hideExcluded = !hideExcluded
                                                },
                                            )
                                        }
                                    },
                                )

                                if (clusterMap != null && !isCompactSquare) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        StudioFilterPill(
                                            label = if (hideExcluded) "Wallets only" else "Hide LP",
                                            active = hideExcluded,
                                            onClick = {
                                                HapticEngine.pulseTick(ctx)
                                                hideExcluded = !hideExcluded
                                            },
                                        )
                                        if (clusterMap.linkedClusterCount > 0) {
                                            StudioFilterPill(
                                                label = "Connected only",
                                                active = linkedOnly,
                                                onClick = {
                                                    HapticEngine.pulseTick(ctx)
                                                    linkedOnly = !linkedOnly
                                                },
                                            )
                                        }
                                        clusterMap.clusters.forEach { cl ->
                                            val cCol = clusterAccentColor(cl.clusterId)
                                            StudioMetricGlassChip(
                                                label = cl.label,
                                                value = "${String.format(Locale.US, "%.1f%%", cl.combinedPct)}",
                                                tint = cCol,
                                                onClick = {
                                                    HapticEngine.pulseTick(ctx)
                                                    clusterMap.nodes.firstOrNull { it.clusterId == cl.clusterId }?.let { selectedNodeId = it.id }
                                                },
                                            )
                                        }
                                        StudioMetricGlassChip(
                                            label = "Top ${clusterMap.walletHoldersAnalyzed}",
                                            value = "${String.format(Locale.US, "%.1f%%", clusterMap.topHoldersSupplyPct)}",
                                            tint = VigilPalette.InkPrimary,
                                        )
                                    }
                                }
                            }

                            StudioZoomControls(
                                onZoomIn = { zoomStep = 1.28f; zoomTrigger++ },
                                onZoomOut = { zoomStep = 0.78f; zoomTrigger++ },
                                onFit = { fitTrigger++ },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 12.dp),
                            )

                            if (selectedNode == null && clusterMap != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xD9151311),
                                    border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        TokenClusterLegendRow(wrap = false)
                                        if (!isCompactSquare) {
                                            Text(
                                                text = clusterMap.verdictHeadline,
                                                color = VigilPalette.InkSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            text = TOKEN_HOLDER_SCOPE_COMPACT,
                                            color = VigilPalette.InkMuted,
                                            fontSize = 10.sp,
                                            lineHeight = 13.sp,
                                            maxLines = if (isCompactSquare) 1 else 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = selectedNode != null,
                                enter = fadeIn() + slideInVertically { it / 2 },
                                exit = fadeOut() + slideOutVertically { it / 2 },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(12.dp),
                            ) {
                                selectedNode?.let { node ->
                                    SelectedClusterNodeCard(
                                        node = node,
                                        evidenceLine = relatedEdge?.evidence,
                                        displayCurrency = state.displayCurrency,
                                        usdToDisplayRate = state.usdToDisplayRate,
                                        alreadyWatched = isAddressWatched(node.address),
                                        onCopyAddress = { copyToClipboard(ctx, node.address) },
                                        onTraceWalletFlow = {
                                            HapticEngine.pulseTick(ctx)
                                            onSwitchToWalletFlow(node.address, "mainnet", "#${node.rank} ${node.label}")
                                        },
                                        onWatchWallet = {
                                            HapticEngine.pulseTick(ctx)
                                            onWatchWallet(
                                                node.address,
                                                node.clusterLabel ?: if (node.entityType != BubbleEntityType.WALLET) node.label else null,
                                            )
                                        },
                                        onDismiss = { selectedNodeId = null },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioFloatingTopBar(
    title: String,
    badge: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xE0191614),
                border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_back),
                        contentDescription = "Exit full screen graph",
                        tint = VigilPalette.InkPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xD9161412),
                border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = badge,
                        color = VigilPalette.Volt,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

@Composable
private fun StudioZoomControls(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onFit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xE0161412),
        border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onZoomIn),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_v_plus),
                    contentDescription = "Zoom in",
                    tint = VigilPalette.InkPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onZoomOut),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_v_minus),
                    contentDescription = "Zoom out",
                    tint = VigilPalette.InkPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onFit),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_v_fit),
                    contentDescription = "Fit graph to screen",
                    tint = VigilPalette.Volt,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun StudioFilterPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) VigilPalette.VoltContainer else Color(0xD9161412),
        border = BorderStroke(0.75.dp, if (active) VigilPalette.Volt else VigilPalette.BorderSubtle),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = if (active) VigilPalette.Volt else VigilPalette.InkSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun StudioMetricGlassChip(
    label: String,
    value: String,
    tint: Color,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xD9161412),
        border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
        modifier = if (onClick != null) {
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onClick)
        } else {
            Modifier
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(text = label, color = VigilPalette.InkMuted, fontSize = 11.sp)
            Text(text = value, color = tint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun StudioStateFallback(
    isLoading: Boolean,
    error: String?,
    emptyText: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            if (isLoading) {
                CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.6.dp, modifier = Modifier.size(32.dp))
                Text(
                    text = "Loading wallet map...",
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.5.sp,
                )
            } else {
                VexMascot(mood = if (error != null) VexMood.OFFLINE else VexMood.CALM, size = 76.dp)
                Text(
                    text = error ?: emptyText,
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.5.sp,
                )
                if (error != null) {
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.sm),
                        color = VigilPalette.VoltContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(VigilRadius.sm))
                            .clickable(onClick = onRetry),
                    ) {
                        Text(
                            text = "Retry",
                            color = VigilPalette.Volt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
    }
}
