package com.vigilseeker.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.data.BubbleEntityType
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.FlowDirectionKind
import com.vigilseeker.app.data.HolderLinkKind
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.TokenClusterMapResult
import com.vigilseeker.app.data.TokenClusterNode
import com.vigilseeker.app.data.WalletFlowEdge
import com.vigilseeker.app.data.WalletFlowMapResult
import com.vigilseeker.app.data.WalletFlowNode
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.BubbleGraphLayoutEngine
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.VigilClipboard
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// =========================================================================
// 0. HONEST PLAIN-ENGLISH SCOPE DISCLAIMERS (Shared Inline & Full-Screen)
// =========================================================================

internal const val WALLET_FLOW_SCOPE_NOTE =
    "Scope: up to ~50 recent transfers plus initial funding (2 layers by default, up to 4 via Trace deeper). Dust under \$0.50 is hidden."
internal const val WALLET_FLOW_SCOPE_COMPACT =
    "Scope: ~50 recent transfers + initial funding, dust < \$0.50 hidden"
internal const val TOKEN_HOLDER_SCOPE_NOTE =
    "Scope: top 32 holders; checks shared funding and direct transfers across top 16 non-pool wallets. Pools and exchanges are excluded."
internal const val TOKEN_HOLDER_SCOPE_COMPACT =
    "Scope: top 32 holders, links checked on top 16 non-pool wallets"

// =========================================================================
// 1. WALLET SOURCE & FLOW BUBBLE SECTION (Inline Preview + Responsive Split + Full-Screen Launch)
// =========================================================================

@Composable
fun WalletFlowBubbleSection(
    rootAddress: String,
    network: String,
    flowMaps: Map<String, WalletFlowMapResult>,
    loadingKeys: Set<String>,
    expandingNodeKeys: Set<String> = emptySet(),
    errors: Map<String, String>,
    displayCurrency: DisplayCurrency,
    usdToDisplayRate: Double,
    isAddressWatched: (String) -> Boolean,
    onLoadFlowMap: (address: String, network: String, force: Boolean) -> Unit,
    onExpandFlowNode: (rootAddress: String, nodeAddress: String, network: String) -> Unit = { _, _, _ -> },
    onWatchWallet: (address: String, label: String?) -> Unit,
    onOpenFullScreen: ((address: String, network: String, title: String?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val net = if (network.equals("devnet", ignoreCase = true)) "devnet" else "mainnet"
    var traceStack by remember(rootAddress, net) { mutableStateOf(listOf(rootAddress)) }
    val activeAddress = traceStack.lastOrNull() ?: rootAddress
    val activeKey = "$net:$activeAddress"

    val flowMap = flowMaps[activeKey]
    val isLoading = activeKey in loadingKeys
    val errorMsg = errors[activeKey]

    LaunchedEffect(activeAddress, net) {
        onLoadFlowMap(activeAddress, net, false)
    }

    var selectedNodeId by remember(activeKey, flowMap?.fetchedAtMs) {
        mutableStateOf(
            flowMap?.nodes?.firstOrNull { it.isPrimaryFunder }?.id
                ?: flowMap?.nodes?.firstOrNull { it.direction != FlowDirectionKind.TARGET }?.id
                ?: flowMap?.nodes?.firstOrNull()?.id,
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (traceStack.size > 1) {
            Surface(
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.SurfaceLow,
                border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                traceStack = traceStack.dropLast(1)
                            }
                            .padding(vertical = 2.dp, horizontal = 4.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_back),
                            contentDescription = "Back one step",
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Step ${traceStack.size - 1}: ${PriceFormatter.shortAddress(activeAddress, 4, 4)}",
                            color = VigilPalette.InkPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "Reset",
                        color = VigilPalette.Volt,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                traceStack = listOf(rootAddress)
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        when {
            (isLoading || errorMsg == null) && flowMap == null -> {
                GraphLoadingCard(message = "Tracing where funds came from...")
            }

            errorMsg != null && flowMap == null -> {
                GraphErrorCard(
                    title = "Could not load wallet map",
                    detail = errorMsg,
                    onRetry = {
                        HapticEngine.pulseTick(ctx)
                        onLoadFlowMap(activeAddress, net, true)
                    },
                )
            }

            flowMap == null -> {
                GraphEmptyCard(
                    title = "No recent transfers found",
                    body = "Recent transfers and funding sources load automatically.",
                )
            }

            flowMap.nodes.size <= 1 -> {
                GraphEmptyCard(
                    title = flowMap.headline.ifBlank { "No recent transfers found" },
                    body = if (flowMap.filteredDustCount > 0) {
                        "Hid ${flowMap.filteredDustCount} tiny dust transfers under \$0.50. No larger transfers were found yet."
                    } else {
                        "No recent transfers or swaps were found for this wallet on ${net.replaceFirstChar { it.uppercase() }}."
                    },
                )
            }

            else -> {
                val selectedNode = flowMap.nodes.firstOrNull { it.id == selectedNodeId } ?: flowMap.nodes.first()
                val isExpandingSelected = "$net:${selectedNode.address}" in expandingNodeKeys

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isWideLayout = maxWidth >= 580.dp
                    val canvasHeight = when {
                        isWideLayout -> 430.dp
                        maxWidth >= 400.dp -> 390.dp
                        else -> 360.dp
                    }

                    if (isWideLayout) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier.weight(1.45f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(VigilRadius.md),
                                    color = Color(0xFF0B0A09),
                                    border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(canvasHeight),
                                ) {
                                    WalletFlowInteractiveCanvas(
                                        flowMap = flowMap,
                                        selectedNodeId = selectedNodeId,
                                        displayCurrency = displayCurrency,
                                        usdToDisplayRate = usdToDisplayRate,
                                        interactiveFullMode = false,
                                        hideDexNodes = false,
                                        onSelectNode = { id ->
                                            HapticEngine.pulseTick(ctx)
                                            selectedNodeId = id
                                        },
                                        onOpenFullScreen = onOpenFullScreen?.let { cb ->
                                            { cb(activeAddress, net, flowMap.nodes.firstOrNull { it.hop == 0 }?.label) }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                WalletFlowLegendRow()
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                WalletFlowSummaryCard(
                                    flowMap = flowMap,
                                    isLoading = isLoading,
                                    displayCurrency = displayCurrency,
                                    usdToDisplayRate = usdToDisplayRate,
                                )
                                SelectedFlowNodeCard(
                                    node = selectedNode,
                                    network = net,
                                    displayCurrency = displayCurrency,
                                    usdToDisplayRate = usdToDisplayRate,
                                    alreadyWatched = isAddressWatched(selectedNode.address),
                                    isExpanding = isExpandingSelected,
                                    onCopyAddress = { copyToClipboard(ctx, selectedNode.address) },
                                    onExpandInPlace = {
                                        HapticEngine.pulseTick(ctx)
                                        onExpandFlowNode(activeAddress, selectedNode.address, net)
                                    },
                                    onTraceWallet = {
                                        HapticEngine.pulseTick(ctx)
                                        if (selectedNode.canTrace && selectedNode.address != activeAddress) {
                                            traceStack = traceStack + selectedNode.address
                                        }
                                    },
                                    onWatchWallet = {
                                        HapticEngine.pulseTick(ctx)
                                        onWatchWallet(
                                            selectedNode.address,
                                            if (selectedNode.entityType != BubbleEntityType.WALLET) selectedNode.label else null,
                                        )
                                    },
                                    onOpenSolscan = { openSolscanAddress(ctx, selectedNode.address, net) },
                                )
                                GraphScopeDisclaimerCard(text = WALLET_FLOW_SCOPE_NOTE)
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            WalletFlowSummaryCard(
                                flowMap = flowMap,
                                isLoading = isLoading,
                                displayCurrency = displayCurrency,
                                usdToDisplayRate = usdToDisplayRate,
                            )

                            Surface(
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = Color(0xFF0B0A09),
                                border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(canvasHeight),
                            ) {
                                WalletFlowInteractiveCanvas(
                                    flowMap = flowMap,
                                    selectedNodeId = selectedNodeId,
                                    displayCurrency = displayCurrency,
                                    usdToDisplayRate = usdToDisplayRate,
                                    interactiveFullMode = false,
                                    hideDexNodes = false,
                                    onSelectNode = { id ->
                                        HapticEngine.pulseTick(ctx)
                                        selectedNodeId = id
                                    },
                                    onOpenFullScreen = onOpenFullScreen?.let { cb ->
                                        { cb(activeAddress, net, flowMap.nodes.firstOrNull { it.hop == 0 }?.label) }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            WalletFlowLegendRow()

                            SelectedFlowNodeCard(
                                node = selectedNode,
                                network = net,
                                displayCurrency = displayCurrency,
                                usdToDisplayRate = usdToDisplayRate,
                                alreadyWatched = isAddressWatched(selectedNode.address),
                                isExpanding = isExpandingSelected,
                                onCopyAddress = { copyToClipboard(ctx, selectedNode.address) },
                                onExpandInPlace = {
                                    HapticEngine.pulseTick(ctx)
                                    onExpandFlowNode(activeAddress, selectedNode.address, net)
                                },
                                onTraceWallet = {
                                    HapticEngine.pulseTick(ctx)
                                    if (selectedNode.canTrace && selectedNode.address != activeAddress) {
                                        traceStack = traceStack + selectedNode.address
                                    }
                                },
                                onWatchWallet = {
                                    HapticEngine.pulseTick(ctx)
                                    onWatchWallet(
                                        selectedNode.address,
                                        if (selectedNode.entityType != BubbleEntityType.WALLET) selectedNode.label else null,
                                    )
                                },
                                onOpenSolscan = { openSolscanAddress(ctx, selectedNode.address, net) },
                            )

                            GraphScopeDisclaimerCard(text = WALLET_FLOW_SCOPE_NOTE)
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 2. TOKEN HOLDER CLUSTER BUBBLE SECTION (Inline Preview + Responsive Split + Full-Screen Launch)
// =========================================================================

@Composable
fun TokenClusterBubbleSection(
    tokenMint: String,
    tokenSymbol: String = "",
    tokenName: String = "",
    clusterMap: TokenClusterMapResult?,
    isLoading: Boolean,
    errorMessage: String?,
    displayCurrency: DisplayCurrency,
    usdToDisplayRate: Double,
    isAddressWatched: (String) -> Boolean,
    onLoadClusterMap: (force: Boolean) -> Unit,
    onTraceWalletFlow: (address: String) -> Unit,
    onWatchWallet: (address: String, label: String?) -> Unit,
    onOpenFullScreen: ((mint: String, symbol: String, name: String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    LaunchedEffect(tokenMint) {
        onLoadClusterMap(false)
    }

    var selectedNodeId by remember(tokenMint, clusterMap?.fetchedAtMs) {
        mutableStateOf(
            clusterMap?.nodes?.firstOrNull { it.clusterId != null }?.id
                ?: clusterMap?.nodes?.firstOrNull { !it.excludedFromRisk }?.id
                ?: clusterMap?.nodes?.firstOrNull()?.id,
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            isLoading && clusterMap == null -> {
                GraphLoadingCard(message = "Checking if top holders are connected...")
            }

            errorMessage != null && clusterMap == null -> {
                GraphErrorCard(
                    title = "Holder map unavailable",
                    detail = errorMessage,
                    onRetry = {
                        HapticEngine.pulseTick(ctx)
                        onLoadClusterMap(true)
                    },
                )
            }

            clusterMap == null || clusterMap.nodes.isEmpty() -> Unit

            else -> {
                val selectedNode = clusterMap.nodes.firstOrNull { it.id == selectedNodeId } ?: clusterMap.nodes.first()
                val relatedEdge = clusterMap.edges.firstOrNull {
                    it.fromId == selectedNode.id || it.toId == selectedNode.id
                }

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isWideLayout = maxWidth >= 580.dp
                    val canvasHeight = when {
                        isWideLayout -> 430.dp
                        maxWidth >= 400.dp -> 390.dp
                        else -> 360.dp
                    }

                    if (isWideLayout) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier.weight(1.45f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(VigilRadius.md),
                                    color = Color(0xFF0B0A09),
                                    border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(canvasHeight),
                                ) {
                                    TokenClusterInteractiveCanvas(
                                        clusterMap = clusterMap,
                                        selectedNodeId = selectedNodeId,
                                        interactiveFullMode = false,
                                        hideExcluded = false,
                                        linkedOnly = false,
                                        onSelectNode = { id ->
                                            HapticEngine.pulseTick(ctx)
                                            selectedNodeId = id
                                        },
                                        onOpenFullScreen = onOpenFullScreen?.let { cb ->
                                            { cb(tokenMint, tokenSymbol.ifBlank { "TOKEN" }, tokenName.ifBlank { tokenSymbol }) }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                TokenClusterLegendRow()
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                TokenClusterSummaryCard(
                                    clusterMap = clusterMap,
                                    isLoading = isLoading,
                                    onSelectCluster = { cid ->
                                        HapticEngine.pulseTick(ctx)
                                        clusterMap.nodes.firstOrNull { it.clusterId == cid }?.let { selectedNodeId = it.id }
                                    },
                                )
                                SelectedClusterNodeCard(
                                    node = selectedNode,
                                    evidenceLine = relatedEdge?.evidence,
                                    displayCurrency = displayCurrency,
                                    usdToDisplayRate = usdToDisplayRate,
                                    alreadyWatched = isAddressWatched(selectedNode.address),
                                    onCopyAddress = { copyToClipboard(ctx, selectedNode.address) },
                                    onTraceWalletFlow = {
                                        HapticEngine.pulseTick(ctx)
                                        onTraceWalletFlow(selectedNode.address)
                                    },
                                    onWatchWallet = {
                                        HapticEngine.pulseTick(ctx)
                                        onWatchWallet(
                                            selectedNode.address,
                                            selectedNode.clusterLabel ?: if (selectedNode.entityType != BubbleEntityType.WALLET) selectedNode.label else null,
                                        )
                                    },
                                )
                                GraphScopeDisclaimerCard(text = TOKEN_HOLDER_SCOPE_NOTE)
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TokenClusterSummaryCard(
                                clusterMap = clusterMap,
                                isLoading = isLoading,
                                onSelectCluster = { cid ->
                                    HapticEngine.pulseTick(ctx)
                                    clusterMap.nodes.firstOrNull { it.clusterId == cid }?.let { selectedNodeId = it.id }
                                },
                            )

                            Surface(
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = Color(0xFF0B0A09),
                                border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(canvasHeight),
                            ) {
                                TokenClusterInteractiveCanvas(
                                    clusterMap = clusterMap,
                                    selectedNodeId = selectedNodeId,
                                    interactiveFullMode = false,
                                    hideExcluded = false,
                                    linkedOnly = false,
                                    onSelectNode = { id ->
                                        HapticEngine.pulseTick(ctx)
                                        selectedNodeId = id
                                    },
                                    onOpenFullScreen = onOpenFullScreen?.let { cb ->
                                        { cb(tokenMint, tokenSymbol.ifBlank { "TOKEN" }, tokenName.ifBlank { tokenSymbol }) }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            TokenClusterLegendRow()

                            SelectedClusterNodeCard(
                                node = selectedNode,
                                evidenceLine = relatedEdge?.evidence,
                                displayCurrency = displayCurrency,
                                usdToDisplayRate = usdToDisplayRate,
                                alreadyWatched = isAddressWatched(selectedNode.address),
                                onCopyAddress = { copyToClipboard(ctx, selectedNode.address) },
                                onTraceWalletFlow = {
                                    HapticEngine.pulseTick(ctx)
                                    onTraceWalletFlow(selectedNode.address)
                                },
                                onWatchWallet = {
                                    HapticEngine.pulseTick(ctx)
                                    onWatchWallet(
                                        selectedNode.address,
                                        selectedNode.clusterLabel ?: if (selectedNode.entityType != BubbleEntityType.WALLET) selectedNode.label else null,
                                    )
                                },
                            )

                            GraphScopeDisclaimerCard(text = TOKEN_HOLDER_SCOPE_NOTE)
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 3. LUMINOUS 3D INTERACTIVE WALLET FLOW CANVAS (Used Inline & Full-Screen)
// =========================================================================

@Composable
internal fun WalletFlowInteractiveCanvas(
    flowMap: WalletFlowMapResult,
    selectedNodeId: String?,
    displayCurrency: DisplayCurrency,
    usdToDisplayRate: Double,
    interactiveFullMode: Boolean,
    hideDexNodes: Boolean,
    onSelectNode: (String?) -> Unit,
    onOpenFullScreen: (() -> Unit)? = null,
    externalZoomTrigger: Int = 0,
    externalZoomStep: Float = 1f,
    externalFitTrigger: Int = 0,
    safeTop: Dp = if (interactiveFullMode) 96.dp else 44.dp,
    safeBottom: Dp = if (interactiveFullMode) 82.dp else 28.dp,
    safeLeft: Dp = 10.dp,
    safeRight: Dp = if (interactiveFullMode) 56.dp else 10.dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val safeTopPx = with(density) { safeTop.toPx() }
    val safeBottomPx = with(density) { safeBottom.toPx() }
    val safeLeftPx = with(density) { safeLeft.toPx() }
    val safeRightPx = with(density) { safeRight.toPx() }

    val filteredNodes = remember(flowMap.nodes, hideDexNodes) {
        if (!hideDexNodes) flowMap.nodes
        else flowMap.nodes.filter { it.entityType != BubbleEntityType.DEX || it.hop == 0 }
    }
    val visibleIdSet = remember(filteredNodes) { filteredNodes.map { it.id }.toHashSet() }
    val filteredEdges = remember(flowMap.edges, visibleIdSet) {
        flowMap.edges.filter { it.fromId in visibleIdSet && it.toId in visibleIdSet }
    }

    val solution = remember(filteredNodes, filteredEdges, canvasSize, safeTopPx, safeBottomPx, safeLeftPx, safeRightPx) {
        if (canvasSize.width > 0 && canvasSize.height > 0) {
            BubbleGraphLayoutEngine.solveResponsiveWalletFlowLayout(
                nodes = filteredNodes,
                edges = filteredEdges,
                viewportWidth = canvasSize.width.toFloat(),
                viewportHeight = canvasSize.height.toFloat(),
                safeTopPx = safeTopPx,
                safeBottomPx = safeBottomPx,
                safeLeftPx = safeLeftPx,
                safeRightPx = safeRightPx,
            )
        } else null
    }

    // Mutable positions map so users can physically DRAG bubbles in full-screen mode!
    var liveBubbles by remember(solution) {
        mutableStateOf(solution?.bubbles ?: emptyMap())
    }

    var scale by remember(solution) { mutableFloatStateOf(solution?.fitTransform?.scale ?: 1f) }
    var panOffset by remember(solution) {
        mutableStateOf(
            if (solution != null) Offset(solution.fitTransform.panX, solution.fitTransform.panY) else Offset.Zero,
        )
    }
    var draggedNodeId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalZoomTrigger) {
        if (externalZoomTrigger > 0) {
            scale = (scale * externalZoomStep).coerceIn(0.42f, 3.6f)
        }
    }
    LaunchedEffect(externalFitTrigger) {
        if (externalFitTrigger > 0 && solution != null) {
            val fit = BubbleGraphLayoutEngine.computeFitTransform(
                bubbles = liveBubbles.values,
                viewportWidth = canvasSize.width.toFloat(),
                viewportHeight = canvasSize.height.toFloat(),
                worldWidth = solution.worldWidth,
                worldHeight = solution.worldHeight,
                paddingFraction = 0.05f,
                safeTopPx = safeTopPx,
                safeBottomPx = safeBottomPx,
                safeLeftPx = safeLeftPx,
                safeRightPx = safeRightPx,
            )
            scale = fit.scale
            panOffset = Offset(fit.panX, fit.panY)
        }
    }

    val connectedIds = remember(selectedNodeId, filteredEdges) {
        if (selectedNodeId == null) emptySet()
        else buildSet {
            add(selectedNodeId)
            for (e in filteredEdges) {
                if (e.fromId == selectedNodeId) add(e.toId)
                if (e.toId == selectedNodeId) add(e.fromId)
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "flow_orb_anim")
    val flowPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "flow_spark_phase",
    )
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "target_radar_pulse",
    )

    val labelPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val subPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    }
    val edgeTextPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = with(density) { 9.5.sp.toPx() }
        }
    }

    val fitScale = solution?.fitTransform?.scale ?: 1f
    val worldW = solution?.worldWidth ?: canvasSize.width.toFloat().coerceAtLeast(1f)
    val worldH = solution?.worldHeight ?: canvasSize.height.toFloat().coerceAtLeast(1f)
    val nodeById = remember(filteredNodes) { filteredNodes.associateBy { it.id } }

    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(flowMap.address, flowMap.fetchedAtMs, interactiveFullMode, solution) {
                    val touchSlopPx = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var totalDrag = 0f
                        var didPinch = false
                        val viewCx = size.width * 0.5f
                        val viewCy = size.height * 0.5f
                        val wCx = worldW * 0.5f
                        val wCy = worldH * 0.5f

                        fun screenToWorld(p: Offset): Offset = Offset(
                            x = (p.x - viewCx - panOffset.x) / scale + wCx,
                            y = (p.y - viewCy - panOffset.y) / scale + wCy,
                        )

                        val downWorld = screenToWorld(downPos)
                        val hitOnDown = BubbleGraphLayoutEngine.hitTestBubble(
                            bubbles = liveBubbles.values,
                            tapX = downWorld.x,
                            tapY = downWorld.y,
                            extraPaddingPx = with(density) { 10.dp.toPx() } / scale,
                        )
                        var activeDragNode: String? = null

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                didPinch = true
                                activeDragNode = null
                                draggedNodeId = null
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextScale = (scale * zoomChange).coerceIn(0.42f, 3.6f)
                                scale = nextScale
                                val maxPanX = (worldW * nextScale * 0.62f).coerceAtLeast(size.width * 0.45f)
                                val maxPanY = (worldH * nextScale * 0.62f).coerceAtLeast(size.height * 0.45f)
                                panOffset = Offset(
                                    x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                    y = (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY),
                                )
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (pressed.size == 1 && !didPinch) {
                                val change = pressed.first()
                                val delta = change.positionChange()
                                totalDrag += hypot(delta.x, delta.y)
                                val isZoomedInline = !interactiveFullMode && abs(scale - fitScale) > 0.08f
                                if (totalDrag > touchSlopPx) {
                                    if (interactiveFullMode && hitOnDown != null) {
                                        // Live tactile node dragging in Full-Screen Studio!
                                        activeDragNode = hitOnDown
                                        draggedNodeId = hitOnDown
                                        val curWorld = screenToWorld(change.position)
                                        liveBubbles = BubbleGraphLayoutEngine.dragBubbleWithSeparation(
                                            current = liveBubbles,
                                            draggedId = hitOnDown,
                                            newX = curWorld.x,
                                            newY = curWorld.y,
                                            minGapPx = with(density) { 8.dp.toPx() },
                                        )
                                        change.consume()
                                    } else if (interactiveFullMode || isZoomedInline) {
                                        // Smooth camera panning (only steals scroll in full-screen or when zoomed in!)
                                        val maxPanX = (worldW * scale * 0.62f).coerceAtLeast(size.width * 0.45f)
                                        val maxPanY = (worldH * scale * 0.62f).coerceAtLeast(size.height * 0.45f)
                                        panOffset = Offset(
                                            x = (panOffset.x + delta.x).coerceIn(-maxPanX, maxPanX),
                                            y = (panOffset.y + delta.y).coerceIn(-maxPanY, maxPanY),
                                        )
                                        change.consume()
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        draggedNodeId = null
                        if (!didPinch && totalDrag <= touchSlopPx) {
                            if (hitOnDown != null) {
                                onSelectNode(hitOnDown)
                            } else if (interactiveFullMode) {
                                onSelectNode(null)
                            }
                        }
                    }
                },
        ) {
            val viewCx = size.width * 0.5f
            val viewCy = size.height * 0.5f
            val wCx = worldW * 0.5f
            val wCy = worldH * 0.5f

            fun toScreen(x: Float, y: Float): Offset = Offset(
                x = viewCx + (x - wCx) * scale + panOffset.x,
                y = viewCy + (y - wCy) * scale + panOffset.y,
            )

            // 1. Atmospheric vignette + pan/zoom-synced architectural dot matrix
            drawSpatialDotGrid(
                panOffset = panOffset,
                scale = scale,
                viewCx = viewCx,
                viewCy = viewCy,
                gridSpacingPx = with(density) { 36.dp.toPx() },
            )

            // Subtle concentric telemetry guides around Target orb
            val targetBubble = liveBubbles[flowMap.address]
            if (targetBubble != null) {
                val tScreen = toScreen(targetBubble.x, targetBubble.y)
                for (ring in 1..3) {
                    drawCircle(
                        color = VigilPalette.BorderSubtle.copy(alpha = 0.22f - ring * 0.04f),
                        radius = (targetBubble.radius * (1.7f + ring * 1.45f)) * scale,
                        center = tScreen,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }

            // 2. Volume-weighted curved conduits + directional arrowheads + animated light pulses
            val hasSelection = selectedNodeId != null
            val orderedEdges = filteredEdges.sortedByDescending { it.usdValue * 1000.0 + it.txCount }
            val placedBadgeCenters = ArrayList<Offset>(12)
            val minBadgeGapPx = (if (interactiveFullMode) 34.dp else 44.dp).toPx()
            val edgeClearancePx = 22.dp.toPx()
            val orbClearancePx = 10.dp.toPx()
            for (edge in orderedEdges) {
                val pFrom = liveBubbles[edge.fromId] ?: continue
                val pTo = liveBubbles[edge.toId] ?: continue
                val sFrom = toScreen(pFrom.x, pFrom.y)
                val sTo = toScreen(pTo.x, pTo.y)
                val isEdgeFocused = !hasSelection || (selectedNodeId == edge.fromId || selectedNodeId == edge.toId)
                val otherNode = if (edge.fromId == flowMap.address) nodeById[edge.toId] else nodeById[edge.fromId]
                val edgeColor = when {
                    otherNode?.isCircular == true -> VigilPalette.Danger
                    edge.hop >= 2 && edge.direction == "INFLOW" -> Color(0xFF19B57A)
                    edge.hop >= 2 -> Color(0xFFD96B38)
                    edge.direction == "INFLOW" -> VigilPalette.Safe
                    edge.direction == "OUTFLOW" -> VigilPalette.Volt
                    else -> Color(0xFF9C948A)
                }
                val edgeAlpha = when {
                    !isEdgeFocused -> 0.14f
                    hasSelection && (selectedNodeId == edge.fromId || selectedNodeId == edge.toId) -> 0.92f
                    edge.hop >= 2 -> 0.45f
                    else -> 0.62f
                }
                val strokeW = ((1.2f + edge.weight.coerceIn(0.15f, 1f) * 2.4f) * (if (isEdgeFocused && hasSelection) 1.2f else 1f)).dp.toPx()

                val rawBadge = if ((hasSelection && isEdgeFocused) || (scale >= 1.32f && edge.hop == 1)) {
                    formatEdgeCompactLabel(edge, displayCurrency, usdToDisplayRate)
                } else null

                val edgeBadge = if (!rawBadge.isNullOrBlank()) {
                    val edx = sTo.x - sFrom.x
                    val edy = sTo.y - sFrom.y
                    val elen = hypot(edx, edy).coerceAtLeast(1f)
                    val fromR = pFrom.radius * scale
                    val toR = pTo.radius * scale
                    if (elen > fromR + toR + edgeClearancePx) {
                        val emidX = (sFrom.x + sTo.x) * 0.5f
                        val emidY = (sFrom.y + sTo.y) * 0.5f
                        val eCurve = (elen * 0.13f).coerceIn(10f, 38f)
                        val ctrlX = emidX - (edy / elen) * eCurve
                        val ctrlY = emidY + (edx / elen) * eCurve
                        val bx = 0.25f * sFrom.x + 0.5f * ctrlX + 0.25f * sTo.x
                        val by = 0.25f * sFrom.y + 0.5f * ctrlY + 0.25f * sTo.y
                        val clearOfEndpoints = hypot(bx - sFrom.x, by - sFrom.y) > fromR + orbClearancePx &&
                            hypot(bx - sTo.x, by - sTo.y) > toR + orbClearancePx
                        val clearOfOtherBadges = placedBadgeCenters.none { hypot(it.x - bx, it.y - by) < minBadgeGapPx }
                        if (clearOfEndpoints && clearOfOtherBadges) {
                            placedBadgeCenters.add(Offset(bx, by))
                            rawBadge
                        } else null
                    } else null
                } else null

                drawDirectedFlowEdge(
                    from = sFrom,
                    to = sTo,
                    destRadiusPx = pTo.radius * scale,
                    color = edgeColor,
                    alpha = edgeAlpha,
                    strokeWidthPx = strokeW,
                    flowPhase = flowPhase,
                    isHighlighted = hasSelection && isEdgeFocused,
                    isBidirectional = edge.direction == "BIDIRECTIONAL",
                    badgeText = edgeBadge,
                    edgeTextPaint = edgeTextPaint,
                )
            }

            // 3. Draw Luminous 3D Orbs (dim background nodes first, selected & target on top!)
            val sortedNodes = filteredNodes.sortedBy { n ->
                when {
                    n.id == draggedNodeId -> 3
                    n.id == selectedNodeId -> 2
                    n.hop == 0 -> 1
                    else -> 0
                }
            }
            for (node in sortedNodes) {
                val pos = liveBubbles[node.id] ?: continue
                val center = toScreen(pos.x, pos.y)
                val r = pos.radius * scale
                // Cull orbs completely outside canvas bounds for 60fps zoom performance
                if (center.x + r < -40f || center.x - r > size.width + 40f ||
                    center.y + r < -40f || center.y - r > size.height + 40f
                ) continue

                val isSelected = node.id == selectedNodeId
                val isFocused = !hasSelection || node.id in connectedIds
                val dimFactor = if (isFocused) 1f else 0.30f

                val (coreCol, rimCol) = when {
                    node.hop == 0 || node.direction == FlowDirectionKind.TARGET ->
                        Color(0xFF3A1D12) to VigilPalette.Volt
                    node.isCircular ->
                        Color(0xFF3A131A) to VigilPalette.Danger
                    node.entityType == BubbleEntityType.CEX ->
                        Color(0xFF36280E) to VigilPalette.Caution
                    node.direction == FlowDirectionKind.SOURCE || node.isPrimaryFunder ->
                        Color(0xFF0E3024) to VigilPalette.Safe
                    node.entityType == BubbleEntityType.DEX || node.entityType == BubbleEntityType.BRIDGE ->
                        Color(0xFF24211E) to Color(0xFFA79E94)
                    else ->
                        Color(0xFF331C11) to VigilPalette.Volt
                }

                drawLuminousOrb(
                    center = center,
                    radius = r,
                    coreColor = coreCol,
                    rimColor = rimCol,
                    dimAlpha = dimFactor,
                    isSelected = isSelected,
                    isTarget = node.hop == 0,
                    isDoubleRing = node.isPrimaryFunder || node.entityType == BubbleEntityType.CEX,
                    isDashed = node.entityType == BubbleEntityType.LP_POOL || node.entityType == BubbleEntityType.VAULT,
                    isHexAccent = node.entityType == BubbleEntityType.DEX,
                    isHop2 = node.hop >= 2,
                    pulsePhase = pulsePhase,
                )

                // Crisp zoom-aware typography (auto-fitted strictly inside radius * 1.54f)
                if (r >= with(density) { 12.dp.toPx() }) {
                    val shortLabel = compactBubbleLabel(node.label, r)
                    val subTag = when {
                        node.hop == 0 -> "Checked"
                        node.isPrimaryFunder -> "Funder"
                        node.isCircular -> "2-way"
                        node.entityType == BubbleEntityType.CEX -> "CEX"
                        node.entityType == BubbleEntityType.DEX -> "DEX"
                        node.hop >= 2 -> {
                            val totalUsd = node.inflowUsd + node.outflowUsd
                            if (totalUsd >= 10.0) PriceFormatter.formatCompactDisplay(totalUsd, displayCurrency, usdToDisplayRate)
                            else "Layer ${node.hop}"
                        }
                        else -> {
                            val totalUsd = node.inflowUsd + node.outflowUsd
                            if (totalUsd >= 10.0) PriceFormatter.formatCompactDisplay(totalUsd, displayCurrency, usdToDisplayRate)
                            else "${node.txCount} tx"
                        }
                    }
                    val hasRoomForSub = r >= with(density) { 18.dp.toPx() }
                    val baseMainPx = with(density) { (if (node.hop == 0) 12.5.sp else if (node.hop >= 2) 10.sp else 11.2.sp).toPx() }
                    val minMainPx = with(density) { 7.5.sp.toPx() }
                    labelPaint.color = VigilPalette.InkPrimary.copy(alpha = dimFactor).toArgb()
                    labelPaint.fitToBubble(shortLabel, maxWidthPx = r * 1.54f, baseSizePx = baseMainPx, minSizePx = minMainPx)
                    drawContext.canvas.nativeCanvas.drawText(
                        shortLabel,
                        center.x,
                        center.y + if (hasRoomForSub) -with(density) { 1.5.dp.toPx() } else (labelPaint.textSize * 0.35f),
                        labelPaint,
                    )
                    if (hasRoomForSub) {
                        val baseSubPx = with(density) { (if (node.hop >= 2) 8.4.sp else 9.2.sp).toPx() }
                        val minSubPx = with(density) { 6.8.sp.toPx() }
                        subPaint.color = rimCol.copy(alpha = (0.95f * dimFactor).coerceIn(0f, 1f)).toArgb()
                        subPaint.fitToBubble(subTag, maxWidthPx = r * 1.42f, baseSizePx = baseSubPx, minSizePx = minSubPx)
                        drawContext.canvas.nativeCanvas.drawText(
                            subTag,
                            center.x,
                            center.y + with(density) { 10.5.dp.toPx() },
                            subPaint,
                        )
                    }
                }
            }
        }

        // Top-left live density pill (shows exact mapped nodes & hop depth!)
        if (!interactiveFullMode) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xCC161412),
                border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            ) {
                val maxLayer = (filteredNodes.maxOfOrNull { it.hop } ?: 1).coerceAtLeast(1)
                val depthText = if (maxLayer >= 2) "${filteredNodes.size} wallets, $maxLayer layers" else "${filteredNodes.size} wallets"
                Text(
                    text = depthText,
                    color = VigilPalette.InkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }

            // Top-right Full Screen Launch CTA pill (unmistakable & one tap away!)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (abs(scale - fitScale) > 0.08f) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xD91E1B18),
                        border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (solution != null) {
                                    scale = solution.fitTransform.scale
                                    panOffset = Offset(solution.fitTransform.panX, solution.fitTransform.panY)
                                }
                            },
                    ) {
                        Text(
                            text = "Fit",
                            color = VigilPalette.InkPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                if (onOpenFullScreen != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VigilPalette.Volt,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenFullScreen),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_expand),
                                contentDescription = "Full screen graph",
                                tint = VigilPalette.OnVolt,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "Full screen",
                                color = VigilPalette.OnVolt,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            Text(
                text = "Tap a wallet to inspect, or open full screen",
                color = VigilPalette.InkMuted.copy(alpha = 0.78f),
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

// =========================================================================
// 4. LUMINOUS 3D INTERACTIVE TOKEN CLUSTER CANVAS (Used Inline & Full-Screen)
// =========================================================================

@Composable
internal fun TokenClusterInteractiveCanvas(
    clusterMap: TokenClusterMapResult,
    selectedNodeId: String?,
    interactiveFullMode: Boolean,
    hideExcluded: Boolean,
    linkedOnly: Boolean,
    onSelectNode: (String?) -> Unit,
    onOpenFullScreen: (() -> Unit)? = null,
    externalZoomTrigger: Int = 0,
    externalZoomStep: Float = 1f,
    externalFitTrigger: Int = 0,
    safeTop: Dp = if (interactiveFullMode) 96.dp else 44.dp,
    safeBottom: Dp = if (interactiveFullMode) 82.dp else 28.dp,
    safeLeft: Dp = 10.dp,
    safeRight: Dp = if (interactiveFullMode) 56.dp else 10.dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val safeTopPx = with(density) { safeTop.toPx() }
    val safeBottomPx = with(density) { safeBottom.toPx() }
    val safeLeftPx = with(density) { safeLeft.toPx() }
    val safeRightPx = with(density) { safeRight.toPx() }

    val filteredNodes = remember(clusterMap.nodes, hideExcluded, linkedOnly) {
        clusterMap.nodes.filter { n ->
            val passExcl = !hideExcluded || !n.excludedFromRisk
            val passLink = !linkedOnly || n.clusterId != null
            passExcl && passLink
        }.ifEmpty { clusterMap.nodes }
    }
    val visibleIdSet = remember(filteredNodes) { filteredNodes.map { it.id }.toHashSet() }
    val filteredEdges = remember(clusterMap.edges, visibleIdSet) {
        clusterMap.edges.filter { it.fromId in visibleIdSet && it.toId in visibleIdSet }
    }

    val solution = remember(filteredNodes, filteredEdges, canvasSize, safeTopPx, safeBottomPx, safeLeftPx, safeRightPx) {
        if (canvasSize.width > 0 && canvasSize.height > 0) {
            BubbleGraphLayoutEngine.solveResponsiveTokenClusterLayout(
                nodes = filteredNodes,
                edges = filteredEdges,
                viewportWidth = canvasSize.width.toFloat(),
                viewportHeight = canvasSize.height.toFloat(),
                safeTopPx = safeTopPx,
                safeBottomPx = safeBottomPx,
                safeLeftPx = safeLeftPx,
                safeRightPx = safeRightPx,
            )
        } else null
    }

    var liveBubbles by remember(solution) {
        mutableStateOf(solution?.bubbles ?: emptyMap())
    }
    var scale by remember(solution) { mutableFloatStateOf(solution?.fitTransform?.scale ?: 1f) }
    var panOffset by remember(solution) {
        mutableStateOf(
            if (solution != null) Offset(solution.fitTransform.panX, solution.fitTransform.panY) else Offset.Zero,
        )
    }
    var draggedNodeId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalZoomTrigger) {
        if (externalZoomTrigger > 0) {
            scale = (scale * externalZoomStep).coerceIn(0.42f, 3.6f)
        }
    }
    LaunchedEffect(externalFitTrigger) {
        if (externalFitTrigger > 0 && solution != null) {
            val fit = BubbleGraphLayoutEngine.computeFitTransform(
                bubbles = liveBubbles.values,
                viewportWidth = canvasSize.width.toFloat(),
                viewportHeight = canvasSize.height.toFloat(),
                worldWidth = solution.worldWidth,
                worldHeight = solution.worldHeight,
                paddingFraction = 0.04f,
                safeTopPx = safeTopPx,
                safeBottomPx = safeBottomPx,
                safeLeftPx = safeLeftPx,
                safeRightPx = safeRightPx,
            )
            scale = fit.scale
            panOffset = Offset(fit.panX, fit.panY)
        }
    }

    val connectedIds = remember(selectedNodeId, filteredNodes, filteredEdges) {
        if (selectedNodeId == null) emptySet()
        else {
            val selCluster = filteredNodes.firstOrNull { it.id == selectedNodeId }?.clusterId
            buildSet {
                add(selectedNodeId)
                if (selCluster != null) {
                    filteredNodes.filter { it.clusterId == selCluster }.forEach { add(it.id) }
                }
                for (e in filteredEdges) {
                    if (e.fromId == selectedNodeId) add(e.toId)
                    if (e.toId == selectedNodeId) add(e.fromId)
                }
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "cluster_orb_anim")
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cluster_pulse",
    )

    val labelPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val subPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    }
    val hullLabelPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = with(density) { 10.sp.toPx() }
        }
    }

    val fitScale = solution?.fitTransform?.scale ?: 1f
    val worldW = solution?.worldWidth ?: canvasSize.width.toFloat().coerceAtLeast(1f)
    val worldH = solution?.worldHeight ?: canvasSize.height.toFloat().coerceAtLeast(1f)

    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(clusterMap.tokenAddress, clusterMap.fetchedAtMs, interactiveFullMode, solution) {
                    val touchSlopPx = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var totalDrag = 0f
                        var didPinch = false
                        val viewCx = size.width * 0.5f
                        val viewCy = size.height * 0.5f
                        val wCx = worldW * 0.5f
                        val wCy = worldH * 0.5f

                        fun screenToWorld(p: Offset): Offset = Offset(
                            x = (p.x - viewCx - panOffset.x) / scale + wCx,
                            y = (p.y - viewCy - panOffset.y) / scale + wCy,
                        )

                        val downWorld = screenToWorld(downPos)
                        val hitOnDown = BubbleGraphLayoutEngine.hitTestBubble(
                            bubbles = liveBubbles.values,
                            tapX = downWorld.x,
                            tapY = downWorld.y,
                            extraPaddingPx = with(density) { 10.dp.toPx() } / scale,
                        )

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                didPinch = true
                                draggedNodeId = null
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextScale = (scale * zoomChange).coerceIn(0.42f, 3.6f)
                                scale = nextScale
                                val maxPanX = (worldW * nextScale * 0.62f).coerceAtLeast(size.width * 0.45f)
                                val maxPanY = (worldH * nextScale * 0.62f).coerceAtLeast(size.height * 0.45f)
                                panOffset = Offset(
                                    x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                    y = (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY),
                                )
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (pressed.size == 1 && !didPinch) {
                                val change = pressed.first()
                                val delta = change.positionChange()
                                totalDrag += hypot(delta.x, delta.y)
                                val isZoomedInline = !interactiveFullMode && abs(scale - fitScale) > 0.08f
                                if (totalDrag > touchSlopPx) {
                                    if (interactiveFullMode && hitOnDown != null) {
                                        draggedNodeId = hitOnDown
                                        val curWorld = screenToWorld(change.position)
                                        liveBubbles = BubbleGraphLayoutEngine.dragBubbleWithSeparation(
                                            current = liveBubbles,
                                            draggedId = hitOnDown,
                                            newX = curWorld.x,
                                            newY = curWorld.y,
                                            minGapPx = with(density) { 8.dp.toPx() },
                                        )
                                        change.consume()
                                    } else if (interactiveFullMode || isZoomedInline) {
                                        val maxPanX = (worldW * scale * 0.62f).coerceAtLeast(size.width * 0.45f)
                                        val maxPanY = (worldH * scale * 0.62f).coerceAtLeast(size.height * 0.45f)
                                        panOffset = Offset(
                                            x = (panOffset.x + delta.x).coerceIn(-maxPanX, maxPanX),
                                            y = (panOffset.y + delta.y).coerceIn(-maxPanY, maxPanY),
                                        )
                                        change.consume()
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        draggedNodeId = null
                        if (!didPinch && totalDrag <= touchSlopPx) {
                            if (hitOnDown != null) {
                                onSelectNode(hitOnDown)
                            } else if (interactiveFullMode) {
                                onSelectNode(null)
                            }
                        }
                    }
                },
        ) {
            val viewCx = size.width * 0.5f
            val viewCy = size.height * 0.5f
            val wCx = worldW * 0.5f
            val wCy = worldH * 0.5f

            fun toScreen(x: Float, y: Float): Offset = Offset(
                x = viewCx + (x - wCx) * scale + panOffset.x,
                y = viewCy + (y - wCy) * scale + panOffset.y,
            )

            // 1. Architectural dot-matrix backdrop
            drawSpatialDotGrid(
                panOffset = panOffset,
                scale = scale,
                viewCx = viewCx,
                viewCy = viewCy,
                gridSpacingPx = with(density) { 36.dp.toPx() },
            )

            // 2. Smooth organic Convex Hull membranes wrapping each linked insider cluster
            val groupedByCluster = filteredNodes.filter { it.clusterId != null }.groupBy { it.clusterId!! }
            val pendingHullLabels = ArrayList<Triple<Offset, String, Color>>(groupedByCluster.size)
            for ((cid, members) in groupedByCluster) {
                val memberBubbles = members.mapNotNull { liveBubbles[it.id] }
                if (memberBubbles.size < 2) continue
                val hull = BubbleGraphLayoutEngine.computeClusterHull(memberBubbles, paddingPx = 22f)
                if (hull.size < 3) continue
                val col = clusterAccentColor(cid)
                val screenHull = hull.map { toScreen(it.x, it.y) }
                val path = buildSmoothClosedPath(screenHull)
                drawPath(path = path, color = col.copy(alpha = 0.11f))
                drawPath(
                    path = path,
                    color = col.copy(alpha = 0.42f),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                )
                // Queue cluster summary pill to draw ABOVE orbs so bubbles never clip the label
                val topPt = screenHull.minByOrNull { it.y }
                val clusterMeta = clusterMap.clusters.firstOrNull { it.clusterId == cid }
                if (topPt != null && clusterMeta != null) {
                    val tag = "${clusterMeta.label} (${String.format(Locale.US, "%.1f%%", clusterMeta.combinedPct)})"
                    pendingHullLabels.add(Triple(Offset(topPt.x, topPt.y - with(density) { 8.dp.toPx() }), tag, col))
                }
            }

            // 3. Luminous 3D Holder Orbs
            val hasSelection = selectedNodeId != null
            val sortedNodes = filteredNodes.sortedBy { n ->
                when {
                    n.id == draggedNodeId -> 3
                    n.id == selectedNodeId -> 2
                    n.clusterId != null -> 1
                    else -> 0
                }
            }
            for (node in sortedNodes) {
                val pos = liveBubbles[node.id] ?: continue
                val center = toScreen(pos.x, pos.y)
                val r = pos.radius * scale
                if (center.x + r < -40f || center.x - r > size.width + 40f ||
                    center.y + r < -40f || center.y - r > size.height + 40f
                ) continue

                val isSelected = node.id == selectedNodeId
                val isFocused = !hasSelection || node.id in connectedIds
                val dimFactor = if (isFocused) 1f else 0.32f

                val (coreCol, rimCol) = when {
                    node.clusterId != null -> {
                        val c = clusterAccentColor(node.clusterId)
                        c.copy(alpha = 0.28f) to c
                    }
                    node.entityType == BubbleEntityType.CEX ->
                        Color(0xFF36280E) to VigilPalette.Caution
                    node.excludedFromRisk ->
                        Color(0xFF191715) to Color(0xFF837B72)
                    node.rank <= 3 ->
                        Color(0xFF28221D) to Color(0xFFD6CEC4)
                    else ->
                        Color(0xFF1E1B18) to Color(0xFF9F968C)
                }

                drawLuminousOrb(
                    center = center,
                    radius = r,
                    coreColor = coreCol,
                    rimColor = rimCol,
                    dimAlpha = dimFactor,
                    isSelected = isSelected,
                    isTarget = node.clusterId != null && isSelected,
                    isDoubleRing = node.entityType == BubbleEntityType.CEX || node.clusterId != null,
                    isDashed = node.excludedFromRisk && node.entityType != BubbleEntityType.CEX,
                    isHexAccent = false,
                    isHop2 = false,
                    pulsePhase = pulsePhase,
                )

                if (r >= with(density) { 12.dp.toPx() }) {
                    val pctText = String.format(Locale.US, "%.1f%%", node.percentage)
                    val mainText = if (node.excludedFromRisk && node.entityType != BubbleEntityType.CEX) {
                        compactBubbleLabel(node.entityType.displayLabel, r)
                    } else {
                        pctText
                    }
                    val hasRoomForSub = r >= with(density) { 17.dp.toPx() }
                    val baseMainPx = with(density) { (if (node.rank <= 3) 12.sp else 10.6.sp).toPx() }
                    val minMainPx = with(density) { 7.5.sp.toPx() }
                    labelPaint.color = VigilPalette.InkPrimary.copy(alpha = dimFactor).toArgb()
                    labelPaint.fitToBubble(mainText, maxWidthPx = r * 1.54f, baseSizePx = baseMainPx, minSizePx = minMainPx)
                    drawContext.canvas.nativeCanvas.drawText(
                        mainText,
                        center.x,
                        center.y + if (hasRoomForSub) -with(density) { 1.5.dp.toPx() } else (labelPaint.textSize * 0.35f),
                        labelPaint,
                    )
                    if (hasRoomForSub) {
                        val tag = when {
                            node.clusterLabel != null -> node.clusterLabel.replace("Cluster ", "G-").replace("Group ", "G-")
                            node.entityType == BubbleEntityType.CEX -> "CEX"
                            node.excludedFromRisk -> pctText
                            scale >= 1.35f -> compactBubbleLabel(node.label, r)
                            else -> "#${node.rank}"
                        }
                        val baseSubPx = with(density) { 8.8.sp.toPx() }
                        val minSubPx = with(density) { 6.8.sp.toPx() }
                        subPaint.color = when {
                            node.clusterId != null -> Color(0xFFFFE5E8).copy(alpha = (0.94f * dimFactor).coerceIn(0f, 1f)).toArgb()
                            node.excludedFromRisk && node.entityType != BubbleEntityType.CEX ->
                                VigilPalette.InkSecondary.copy(alpha = dimFactor).toArgb()
                            else -> rimCol.copy(alpha = (0.95f * dimFactor).coerceIn(0f, 1f)).toArgb()
                        }
                        subPaint.fitToBubble(tag, maxWidthPx = r * 1.42f, baseSizePx = baseSubPx, minSizePx = minSubPx)
                        drawContext.canvas.nativeCanvas.drawText(
                            tag,
                            center.x,
                            center.y + with(density) { 10.dp.toPx() },
                            subPaint,
                        )
                    }
                }
            }

            // 4. Luminous perimeter-to-perimeter forensic connection bridges (drawn ABOVE orbs so connected lines are unmistakable)
            for (edge in filteredEdges) {
                val a = liveBubbles[edge.fromId] ?: continue
                val b = liveBubbles[edge.toId] ?: continue
                val sa = toScreen(a.x, a.y)
                val sb = toScreen(b.x, b.y)
                val dx = sb.x - sa.x
                val dy = sb.y - sa.y
                val dist = hypot(dx, dy).coerceAtLeast(1f)
                val ux = dx / dist
                val uy = dy / dist
                val ra = a.radius * scale
                val rb = b.radius * scale
                val startPt = if (dist > ra + rb + 4.dp.toPx()) {
                    Offset(sa.x + ux * (ra + 1.5.dp.toPx()), sa.y + uy * (ra + 1.5.dp.toPx()))
                } else {
                    sa
                }
                val endPt = if (dist > ra + rb + 4.dp.toPx()) {
                    Offset(sb.x - ux * (rb + 1.5.dp.toPx()), sb.y - uy * (rb + 1.5.dp.toPx()))
                } else {
                    sb
                }
                val isSel = !hasSelection || (edge.fromId in connectedIds && edge.toId in connectedIds)
                val edgeColor = when (edge.kind) {
                    HolderLinkKind.SAME_TX_BUNDLE, HolderLinkKind.DIRECT_TRANSFER -> VigilPalette.Danger
                    HolderLinkKind.SHARED_FUNDER -> VigilPalette.Caution
                }
                val dashEffect = if (edge.kind == HolderLinkKind.SHARED_FUNDER) {
                    PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                } else {
                    null
                }
                // Outer luminous aura stroke
                drawLine(
                    color = edgeColor.copy(alpha = if (isSel) 0.34f else 0.08f),
                    start = startPt,
                    end = endPt,
                    strokeWidth = (if (isSel) 6.5.dp else 3.dp).toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = dashEffect,
                )
                // Razor-sharp core bridge line
                drawLine(
                    color = edgeColor.copy(alpha = if (isSel) 0.98f else 0.22f),
                    start = startPt,
                    end = endPt,
                    strokeWidth = (if (isSel) 2.6.dp else 1.5.dp).toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = dashEffect,
                )
                // Bright rim anchor dots & midpoint link bead
                if (isSel) {
                    val anchorR = 3.2.dp.toPx()
                    drawCircle(color = edgeColor, radius = anchorR, center = startPt)
                    drawCircle(color = Color.White.copy(alpha = 0.88f), radius = 1.4.dp.toPx(), center = startPt)
                    drawCircle(color = edgeColor, radius = anchorR, center = endPt)
                    drawCircle(color = Color.White.copy(alpha = 0.88f), radius = 1.4.dp.toPx(), center = endPt)
                    val midPt = Offset((startPt.x + endPt.x) * 0.5f, (startPt.y + endPt.y) * 0.5f)
                    drawCircle(color = Color(0xFF151210), radius = 4.2.dp.toPx(), center = midPt)
                    drawCircle(color = edgeColor, radius = 2.6.dp.toPx(), center = midPt)
                }
            }

            // 5. Draw Cluster Summary Pills ABOVE all orbs so labels are never clipped behind bubbles
            for ((anchor, tag, col) in pendingHullLabels) {
                val textW = hullLabelPaint.measureText(tag)
                val padX = 8.dp.toPx()
                val pillW = textW + padX * 2f
                val pillH = 20.dp.toPx()
                val pillTop = anchor.y - pillH * 0.72f
                drawRoundRect(
                    color = Color(0xEB151210),
                    topLeft = Offset(anchor.x - pillW * 0.5f, pillTop),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f),
                )
                drawRoundRect(
                    color = col.copy(alpha = 0.55f),
                    topLeft = Offset(anchor.x - pillW * 0.5f, pillTop),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f),
                    style = Stroke(width = 0.9.dp.toPx()),
                )
                hullLabelPaint.color = col.toArgb()
                drawContext.canvas.nativeCanvas.drawText(
                    tag,
                    anchor.x,
                    pillTop + pillH * 0.70f,
                    hullLabelPaint,
                )
            }
        }

        if (!interactiveFullMode) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xCC161412),
                border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            ) {
                Text(
                    text = "Top ${filteredNodes.size} holders",
                    color = VigilPalette.InkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (abs(scale - fitScale) > 0.08f) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xD91E1B18),
                        border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (solution != null) {
                                    scale = solution.fitTransform.scale
                                    panOffset = Offset(solution.fitTransform.panX, solution.fitTransform.panY)
                                }
                            },
                    ) {
                        Text(
                            text = "Fit",
                            color = VigilPalette.InkPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                if (onOpenFullScreen != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VigilPalette.Volt,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenFullScreen),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_expand),
                                contentDescription = "Full screen bubble map",
                                tint = VigilPalette.OnVolt,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "Full screen",
                                color = VigilPalette.OnVolt,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            Text(
                text = "Tap any holder, or open full screen to view all ${filteredNodes.size}",
                color = VigilPalette.InkMuted.copy(alpha = 0.78f),
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

// =========================================================================
// 5. SHARED LUMINOUS CANVAS RENDERING PRIMITIVES
// =========================================================================

private fun DrawScope.drawSpatialDotGrid(
    panOffset: Offset,
    scale: Float,
    viewCx: Float,
    viewCy: Float,
    gridSpacingPx: Float,
) {
    // Rich dark Warm Carbon vignette backdrop
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF171310), Color(0xFF0E0C0B), Color(0xFF090807)),
            center = Offset(viewCx, viewCy),
            radius = maxOf(size.width, size.height) * 0.78f,
        ),
    )

    val step = (gridSpacingPx * scale).coerceIn(20f, 96f)
    val ox = ((viewCx + panOffset.x) % step + step) % step
    val oy = ((viewCy + panOffset.y) % step + step) % step
    val dotColor = Color(0xFF2B2622).copy(alpha = 0.65f)
    val dotR = 1.15.dp.toPx()

    var x = ox
    while (x < size.width) {
        var y = oy
        while (y < size.height) {
            drawCircle(color = dotColor, radius = dotR, center = Offset(x, y))
            y += step
        }
        x += step
    }
}

private fun DrawScope.drawLuminousOrb(
    center: Offset,
    radius: Float,
    coreColor: Color,
    rimColor: Color,
    dimAlpha: Float,
    isSelected: Boolean,
    isTarget: Boolean,
    isDoubleRing: Boolean,
    isDashed: Boolean,
    isHexAccent: Boolean,
    isHop2: Boolean,
    pulsePhase: Float,
) {
    // 1. Pulsing sonar wave for Target / Selected Cluster
    if (isTarget) {
        val pulseR = radius * (1.05f + pulsePhase * 0.72f)
        val pulseAlpha = ((1f - pulsePhase) * 0.34f * dimAlpha).coerceIn(0f, 1f)
        drawCircle(
            color = rimColor.copy(alpha = pulseAlpha),
            radius = pulseR,
            center = center,
            style = Stroke(width = 1.6.dp.toPx()),
        )
    }

    // 2. Ambient outer bloom glow
    val glowMult = when {
        isSelected -> 1.85f
        isTarget -> 1.65f
        isDoubleRing -> 1.48f
        else -> 1.32f
    }
    val glowAlpha = (if (isSelected) 0.34f else if (isTarget) 0.26f else if (isHop2) 0.10f else 0.16f) * dimAlpha
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(rimColor.copy(alpha = glowAlpha), Color.Transparent),
            center = center,
            radius = radius * glowMult,
        ),
        radius = radius * glowMult,
        center = center,
    )

    // 3. Sculpted 3D spherical body (off-center top-left luminous light source)
    val lightCenter = Offset(center.x - radius * 0.28f, center.y - radius * 0.28f)
    val sphereBrush = Brush.radialGradient(
        colorStops = arrayOf(
            0.0f to rimColor.copy(alpha = (if (isHop2) 0.26f else 0.36f) * dimAlpha),
            0.48f to coreColor.copy(alpha = (if (isHop2) 0.86f else 0.94f) * dimAlpha),
            1.0f to Color(0xFF0E0C0B).copy(alpha = 0.96f * dimAlpha),
        ),
        center = lightCenter,
        radius = radius * 1.42f,
    )
    drawCircle(brush = sphereBrush, radius = radius, center = center)

    // 4. Optional inner geometric facet for DEX nodes (instant shape distinction!)
    if (isHexAccent && radius >= 18f) {
        val hexPath = Path()
        val hr = radius * 0.80f
        for (i in 0 until 6) {
            val ang = (PI / 3.0) * i - PI / 6.0
            val hx = center.x + cos(ang).toFloat() * hr
            val hy = center.y + sin(ang).toFloat() * hr
            if (i == 0) hexPath.moveTo(hx, hy) else hexPath.lineTo(hx, hy)
        }
        hexPath.close()
        drawPath(
            path = hexPath,
            color = rimColor.copy(alpha = 0.24f * dimAlpha),
            style = Stroke(width = 1.dp.toPx()),
        )
    }

    // 5. Top-left glossy glass specular crescent highlight
    if (radius >= 16f) {
        val inset = 2.6.dp.toPx().coerceAtMost(radius * 0.16f)
        val arcR = (radius - inset).coerceAtLeast(4f)
        drawArc(
            color = Color.White.copy(alpha = (if (isSelected) 0.34f else 0.20f) * dimAlpha),
            startAngle = -142f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(center.x - arcR, center.y - arcR),
            size = Size(arcR * 2f, arcR * 2f),
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
        )
    }

    // 6. Primary luminous perimeter stroke
    val borderCol = if (isSelected) VigilPalette.InkPrimary else rimColor.copy(alpha = (if (isHop2) 0.72f else 0.95f) * dimAlpha)
    drawCircle(
        color = borderCol,
        radius = radius,
        center = center,
        style = Stroke(
            width = (if (isSelected) 2.6.dp else if (isTarget) 2.2.dp else if (isHop2) 1.35.dp else 1.75.dp).toPx(),
            pathEffect = if (isDashed && !isSelected) PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f) else null,
        ),
    )

    // 7. Outer double-ring accent for CEX / Primary Funder / Linked Cluster
    if ((isDoubleRing || isSelected) && radius >= 18f) {
        drawCircle(
            color = (if (isSelected) rimColor else rimColor.copy(alpha = 0.42f)).copy(alpha = (if (isSelected) 0.75f else 0.42f) * dimAlpha),
            radius = radius + 4.dp.toPx(),
            center = center,
            style = Stroke(width = 1.1.dp.toPx()),
        )
    }
}

private fun DrawScope.drawDirectedFlowEdge(
    from: Offset,
    to: Offset,
    destRadiusPx: Float,
    color: Color,
    alpha: Float,
    strokeWidthPx: Float,
    flowPhase: Float,
    isHighlighted: Boolean,
    isBidirectional: Boolean,
    badgeText: String?,
    edgeTextPaint: Paint,
) {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val mid = Offset((from.x + to.x) * 0.5f, (from.y + to.y) * 0.5f)
    val curveMag = (len * 0.13f).coerceIn(10f, 38f)
    val ctrl = Offset(mid.x - (dy / len) * curveMag, mid.y + (dx / len) * curveMag)

    val path = Path().apply {
        moveTo(from.x, from.y)
        quadraticTo(ctrl.x, ctrl.y, to.x, to.y)
    }

    // Soft under-glow for highlighted conduits
    if (isHighlighted) {
        drawPath(
            path = path,
            color = color.copy(alpha = alpha * 0.24f),
            style = Stroke(width = strokeWidthPx * 2.6f, cap = StrokeCap.Round),
        )
    }

    drawPath(
        path = path,
        color = color.copy(alpha = alpha),
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
    )

    // Directional arrowhead parked cleanly just outside the destination orb's rim
    if (!isBidirectional && len > destRadiusPx + 14f) {
        val tanX = to.x - ctrl.x
        val tanY = to.y - ctrl.y
        val tanLen = hypot(tanX, tanY).coerceAtLeast(1f)
        val ux = tanX / tanLen
        val uy = tanY / tanLen
        val tipX = to.x - ux * (destRadiusPx + 4.dp.toPx())
        val tipY = to.y - uy * (destRadiusPx + 4.dp.toPx())
        val headLen = (if (isHighlighted) 8.5.dp else 6.5.dp).toPx()
        val headHalfW = headLen * 0.54f
        val baseX = tipX - ux * headLen
        val baseY = tipY - uy * headLen
        val arrowPath = Path().apply {
            moveTo(tipX, tipY)
            lineTo(baseX - uy * headHalfW, baseY + ux * headHalfW)
            lineTo(baseX + uy * headHalfW, baseY - ux * headHalfW)
            close()
        }
        drawPath(path = arrowPath, color = color.copy(alpha = (alpha * 1.1f).coerceAtMost(1f)))
    }

    // Two synchronized glowing flow sparks travelling smoothly along the Bezier conduit
    val sparkCount = if (isHighlighted) 2 else 1
    for (s in 0 until sparkCount) {
        val t = (flowPhase + s * 0.5f) % 1f
        val inv = 1f - t
        val sx = inv * inv * from.x + 2f * inv * t * ctrl.x + t * t * to.x
        val sy = inv * inv * from.y + 2f * inv * t * ctrl.y + t * t * to.y
        drawCircle(
            color = color.copy(alpha = (alpha * 1.25f).coerceAtMost(1f)),
            radius = (if (isHighlighted) 3.4.dp else 2.2.dp).toPx(),
            center = Offset(sx, sy),
        )
    }

    // Floating midpoint pill label (e.g. "$11.0K" or "4.2 SOL")
    if (!badgeText.isNullOrBlank() && len > 80f) {
        val t = 0.5f
        val mx = 0.25f * from.x + 0.5f * ctrl.x + 0.25f * to.x
        val my = 0.25f * from.y + 0.5f * ctrl.y + 0.25f * to.y
        val textW = edgeTextPaint.measureText(badgeText)
        val padH = 6.dp.toPx()
        val boxW = textW + padH * 2f
        val boxH = 16.dp.toPx()
        drawRoundRect(
            color = Color(0xE6141210),
            topLeft = Offset(mx - boxW * 0.5f, my - boxH * 0.5f),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
        )
        drawRoundRect(
            color = color.copy(alpha = 0.55f),
            topLeft = Offset(mx - boxW * 0.5f, my - boxH * 0.5f),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 0.9.dp.toPx()),
        )
        edgeTextPaint.color = VigilPalette.InkPrimary.toArgb()
        drawContext.canvas.nativeCanvas.drawText(
            badgeText,
            mx,
            my + edgeTextPaint.textSize * 0.34f,
            edgeTextPaint,
        )
    }
}

private fun buildSmoothClosedPath(points: List<Offset>): Path {
    val path = Path()
    if (points.size < 3) return path
    val n = points.size
    val firstMid = Offset((points[n - 1].x + points[0].x) * 0.5f, (points[n - 1].y + points[0].y) * 0.5f)
    path.moveTo(firstMid.x, firstMid.y)
    for (i in 0 until n) {
        val curr = points[i]
        val next = points[(i + 1) % n]
        val mid = Offset((curr.x + next.x) * 0.5f, (curr.y + next.y) * 0.5f)
        path.quadraticTo(curr.x, curr.y, mid.x, mid.y)
    }
    path.close()
    return path
}

// =========================================================================
// 6. REUSABLE SUMMARY, LEGEND & SELECTED INSPECTOR CARDS
// =========================================================================

@Composable
internal fun WalletFlowSummaryCard(
    flowMap: WalletFlowMapResult,
    isLoading: Boolean,
    displayCurrency: DisplayCurrency,
    usdToDisplayRate: Double,
) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        border = BorderStroke(1.dp, VigilPalette.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_risk_flow),
                        contentDescription = null,
                        tint = if (flowMap.circularWalletCount > 0) VigilPalette.Danger else VigilPalette.Volt,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = flowMap.headline,
                        color = VigilPalette.InkPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isLoading) {
                    CircularProgressIndicator(
                        color = VigilPalette.Volt,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowMetricChip(
                    label = "Inflow",
                    value = PriceFormatter.formatCompactDisplay(flowMap.totalInflowUsd, displayCurrency, usdToDisplayRate),
                    tint = VigilPalette.Safe,
                )
                FlowMetricChip(
                    label = "Outflow",
                    value = PriceFormatter.formatCompactDisplay(flowMap.totalOutflowUsd, displayCurrency, usdToDisplayRate),
                    tint = VigilPalette.Volt,
                )
                FlowMetricChip(
                    label = "Wallets",
                    value = "${flowMap.nodes.size}",
                    tint = VigilPalette.InkPrimary,
                )
                val maxLayer = (flowMap.nodes.maxOfOrNull { it.hop } ?: 1).coerceAtLeast(1)
                val deeperCount = maxOf(flowMap.hop2NodeCount, flowMap.nodes.count { it.hop >= 2 })
                if (deeperCount > 0) {
                    FlowMetricChip(
                        label = "Layer $maxLayer",
                        value = "+$deeperCount",
                        tint = VigilPalette.Caution,
                    )
                }
                if (flowMap.circularWalletCount > 0) {
                    FlowMetricChip(
                        label = "2-way",
                        value = "${flowMap.circularWalletCount}",
                        tint = VigilPalette.Danger,
                    )
                }
                if (flowMap.filteredDustCount > 0) {
                    FlowMetricChip(
                        label = "Dust hidden",
                        value = "${flowMap.filteredDustCount}",
                        tint = VigilPalette.InkMuted,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TokenClusterSummaryCard(
    clusterMap: TokenClusterMapResult,
    isLoading: Boolean,
    onSelectCluster: (Int) -> Unit,
) {
    val riskFg = when (clusterMap.clusterRiskLevel) {
        RiskLevel.CRITICAL, RiskLevel.HIGH -> VigilPalette.Danger
        RiskLevel.MODERATE -> VigilPalette.Caution
        RiskLevel.LOW -> VigilPalette.Safe
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        border = BorderStroke(1.dp, VigilPalette.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (clusterMap.linkedClusterCount > 0) "CONNECTED" else "INDEPENDENT",
                    color = riskFg,
                    fontFamily = VigilFonts.Mono,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                    softWrap = false,
                )
                if (isLoading) {
                    CircularProgressIndicator(
                        color = VigilPalette.Volt,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Text(
                text = clusterMap.verdictHeadline,
                color = VigilPalette.InkPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (clusterMap.clusters.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    clusterMap.clusters.forEach { cl ->
                        val cColor = clusterAccentColor(cl.clusterId)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cColor.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectCluster(cl.clusterId) },
                        ) {
                            Text(
                                text = "${cl.label}: ${cl.walletCount} wallets (${String.format(Locale.US, "%.1f%%", cl.combinedPct)})",
                                color = cColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WalletFlowLegendRow(
    wrap: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (wrap) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GraphLegendDot(label = "Source", color = VigilPalette.Safe)
            GraphLegendDot(label = "Exchange", color = VigilPalette.Caution)
            GraphLegendDot(label = "Outflow", color = VigilPalette.Volt)
            GraphLegendDot(label = "2-way", color = VigilPalette.Danger)
            GraphLegendDot(label = "DEX", color = Color(0xFFA79E94))
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GraphLegendDot(label = "Source", color = VigilPalette.Safe)
            GraphLegendDot(label = "Exchange", color = VigilPalette.Caution)
            GraphLegendDot(label = "Outflow", color = VigilPalette.Volt)
            GraphLegendDot(label = "2-way", color = VigilPalette.Danger)
            GraphLegendDot(label = "DEX", color = Color(0xFFA79E94))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TokenClusterLegendRow(
    wrap: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (wrap) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GraphLegendDot(label = "Connected", color = VigilPalette.Danger)
            GraphLegendDot(label = "Independent", color = Color(0xFFD6CEC4))
            GraphLegendDot(label = "Exchange", color = VigilPalette.Caution)
            GraphLegendDot(label = "LP / Vault", color = Color(0xFF837B72))
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GraphLegendDot(label = "Connected", color = VigilPalette.Danger)
            GraphLegendDot(label = "Independent", color = Color(0xFFD6CEC4))
            GraphLegendDot(label = "Exchange", color = VigilPalette.Caution)
            GraphLegendDot(label = "LP / Vault", color = Color(0xFF837B72))
        }
    }
}

@Composable
internal fun SelectedFlowNodeCard(
    node: WalletFlowNode,
    network: String,
    displayCurrency: DisplayCurrency,
    usdToDisplayRate: Double,
    alreadyWatched: Boolean,
    isExpanding: Boolean = false,
    onCopyAddress: () -> Unit,
    onExpandInPlace: (() -> Unit)? = null,
    onTraceWallet: () -> Unit,
    onWatchWallet: () -> Unit,
    onOpenSolscan: () -> Unit,
    onDismiss: (() -> Unit)? = null,
) {
    val badgeInfo = when {
        node.hop == 0 -> "Checked wallet" to VigilPalette.Volt
        node.isPrimaryFunder -> "Main funder" to VigilPalette.Safe
        node.isCircular -> "Sent both ways" to VigilPalette.Danger
        node.entityType == BubbleEntityType.CEX -> "Exchange" to VigilPalette.Caution
        node.entityType == BubbleEntityType.DEX -> "DEX swap" to VigilPalette.InkSecondary
        node.hop >= 2 -> "Earlier source" to VigilPalette.Caution
        node.direction == FlowDirectionKind.SOURCE -> "Funding source" to VigilPalette.Safe
        else -> "Sent to" to VigilPalette.Volt
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = Color(0xF2151311),
        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Line 1: Crisp title + tx count + optional close icon (never crowds badge!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = node.label,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${node.txCount} ${if (node.txCount == 1) "tx" else "txs"}",
                        color = VigilPalette.InkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (onDismiss != null) {
                        VigilCloseButton(
                            onClick = onDismiss,
                            size = 28.dp,
                            iconSize = 13.dp,
                            contentDescription = "Close inspector",
                        )
                    }
                }
            }

            // Line 2: Clean typographic role indicator + short address copy trigger
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(12.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(badgeInfo.second),
                    )
                    Text(
                        text = badgeInfo.first,
                        color = badgeInfo.second,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (node.entityType != BubbleEntityType.DEX) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onCopyAddress)
                            .padding(vertical = 1.dp),
                    ) {
                        Text(
                            text = PriceFormatter.shortAddress(node.address, 5, 5),
                            color = VigilPalette.InkMuted,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = "Copy address",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (node.inflowUsd > 0.0 || node.inflowSol > 0.0) {
                    FlowMetricChip(
                        label = "In",
                        value = if (node.inflowUsd > 0.0) {
                            PriceFormatter.formatCompactDisplay(node.inflowUsd, displayCurrency, usdToDisplayRate)
                        } else {
                            "${String.format(Locale.US, "%.3f", node.inflowSol)} SOL"
                        },
                        tint = VigilPalette.Safe,
                    )
                }
                if (node.outflowUsd > 0.0 || node.outflowSol > 0.0) {
                    FlowMetricChip(
                        label = "Out",
                        value = if (node.outflowUsd > 0.0) {
                            PriceFormatter.formatCompactDisplay(node.outflowUsd, displayCurrency, usdToDisplayRate)
                        } else {
                            "${String.format(Locale.US, "%.3f", node.outflowSol)} SOL"
                        },
                        tint = VigilPalette.Volt,
                    )
                }
            }

            if (node.hop > 0 && node.entityType != BubbleEntityType.DEX) {
                VigilHairline()
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (node.canTrace && onExpandInPlace != null) {
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = VigilPalette.Volt,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .clickable(enabled = !isExpanding, onClick = onExpandInPlace),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isExpanding) {
                                    CircularProgressIndicator(
                                        color = VigilPalette.OnVolt,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(14.dp),
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_plus),
                                        contentDescription = null,
                                        tint = VigilPalette.OnVolt,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isExpanding) "Tracing deeper..." else "Trace deeper",
                                    color = VigilPalette.OnVolt,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    } else if (node.canTrace) {
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = VigilPalette.Volt,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .clickable(onClick = onTraceWallet),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_risk_flow),
                                    contentDescription = null,
                                    tint = VigilPalette.OnVolt,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Trace source",
                                    color = VigilPalette.OnVolt,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (node.canTrace && onExpandInPlace != null) {
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable(onClick = onTraceWallet),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                ) {
                                    Text(
                                        text = "Center",
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }

                        if (node.canTrace && network != "devnet") {
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = if (alreadyWatched) VigilPalette.SafeSurface else VigilPalette.SurfaceMid,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable(enabled = !alreadyWatched, onClick = onWatchWallet),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            if (alreadyWatched) R.drawable.ic_v_check else R.drawable.ic_bell_ping,
                                        ),
                                        contentDescription = null,
                                        tint = if (alreadyWatched) VigilPalette.Safe else VigilPalette.InkPrimary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (alreadyWatched) "Watched" else "Watch",
                                        color = if (alreadyWatched) VigilPalette.Safe else VigilPalette.InkPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .clickable(onClick = onOpenSolscan),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_external),
                                    contentDescription = "Open on Solscan",
                                    tint = VigilPalette.InkSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelectedClusterNodeCard(
    node: TokenClusterNode,
    evidenceLine: String?,
    displayCurrency: DisplayCurrency,
    usdToDisplayRate: Double,
    alreadyWatched: Boolean,
    onCopyAddress: () -> Unit,
    onTraceWalletFlow: () -> Unit,
    onWatchWallet: () -> Unit,
    onDismiss: (() -> Unit)? = null,
) {
    val badgeCol = when {
        node.clusterId != null -> clusterAccentColor(node.clusterId)
        node.entityType == BubbleEntityType.CEX -> VigilPalette.Caution
        node.excludedFromRisk -> VigilPalette.InkMuted
        else -> VigilPalette.Safe
    }
    val badgeText = when {
        node.clusterLabel != null -> node.clusterLabel
        node.entityType != BubbleEntityType.WALLET -> node.entityType.displayLabel
        else -> "Independent"
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = Color(0xF2151311),
        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Line 1: Rank + label on left, Supply % + optional close icon on right (zero vertical badge squish!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "#${node.rank} ${node.label}",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = String.format(Locale.US, "%.2f%%", node.percentage),
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (onDismiss != null) {
                        VigilCloseButton(
                            onClick = onDismiss,
                            size = 28.dp,
                            iconSize = 13.dp,
                            contentDescription = "Close inspector",
                        )
                    }
                }
            }

            // Line 2: Crisp non-wrapping role badge + copyable short address + USD value
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(12.dp)
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(badgeCol),
                        )
                        Text(
                            text = badgeText,
                            color = badgeCol,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onCopyAddress)
                            .padding(vertical = 1.dp),
                    ) {
                        Text(
                            text = PriceFormatter.shortAddress(node.address, 4, 4),
                            color = VigilPalette.InkMuted,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = "Copy holder address",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
                if (node.valueUsd > 0.0) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = PriceFormatter.formatCompactDisplay(
                            node.valueUsd,
                            displayCurrency,
                            usdToDisplayRate,
                        ),
                        color = VigilPalette.InkMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            if (!evidenceLine.isNullOrBlank()) {
                Text(
                    text = evidenceLine,
                    color = badgeCol,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else if (!node.funderLabel.isNullOrBlank()) {
                Text(
                    text = "Funded by ${node.funderLabel}",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                )
            }

            if (!node.excludedFromRisk || node.entityType == BubbleEntityType.CEX) {
                VigilHairline()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = VigilPalette.Volt,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .clickable(onClick = onTraceWalletFlow),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_risk_flow),
                                contentDescription = null,
                                tint = VigilPalette.OnVolt,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Trace flow",
                                color = VigilPalette.OnVolt,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = if (alreadyWatched) VigilPalette.SafeSurface else VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .clickable(enabled = !alreadyWatched, onClick = onWatchWallet),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (alreadyWatched) R.drawable.ic_v_check else R.drawable.ic_v_plus,
                                ),
                                contentDescription = null,
                                tint = if (alreadyWatched) VigilPalette.Safe else VigilPalette.InkPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (alreadyWatched) "Watching" else "Watch",
                                color = if (alreadyWatched) VigilPalette.Safe else VigilPalette.InkPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphLoadingCard(message: String) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        border = BorderStroke(1.dp, VigilPalette.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator(
                color = VigilPalette.Volt,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                color = VigilPalette.InkSecondary,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun GraphErrorCard(title: String, detail: String, onRetry: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        border = BorderStroke(1.dp, VigilPalette.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VexMascot(mood = VexMood.OFFLINE, size = 64.dp)
            Text(
                text = title,
                color = VigilPalette.InkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
            Text(
                text = detail,
                color = VigilPalette.InkMuted,
                fontSize = 12.5.sp,
            )
            Surface(
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.VoltContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(VigilRadius.sm))
                    .clickable(onClick = onRetry),
            ) {
                Text(
                    text = "Retry scan",
                    color = VigilPalette.Volt,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
internal fun GraphScopeDisclaimerCard(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.sm),
        color = VigilPalette.SurfaceLow.copy(alpha = 0.72f),
        border = BorderStroke(0.75.dp, VigilPalette.Hairline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            color = VigilPalette.InkMuted,
            fontSize = 11.sp,
            lineHeight = 15.5.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun GraphEmptyCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        border = BorderStroke(1.dp, VigilPalette.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VexMascot(mood = VexMood.CALM, size = 64.dp)
            Text(
                text = title,
                color = VigilPalette.InkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
            )
            Text(
                text = body,
                color = VigilPalette.InkMuted,
                fontSize = 12.5.sp,
            )
        }
    }
}

@Composable
internal fun FlowMetricChip(label: String, value: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = VigilPalette.SurfaceMid,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = label,
                color = VigilPalette.InkMuted,
                fontSize = 11.sp,
            )
            Text(
                text = value,
                color = tint,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun GraphLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(color),
        )
        Text(
            text = label,
            color = VigilPalette.InkMuted,
            fontSize = 11.sp,
        )
    }
}

internal fun clusterAccentColor(clusterId: Int): Color = when (abs(clusterId - 1) % 3) {
    0 -> VigilPalette.Danger
    1 -> VigilPalette.Volt
    else -> VigilPalette.Caution
}

private fun formatEdgeCompactLabel(
    edge: WalletFlowEdge,
    displayCurrency: DisplayCurrency,
    usdToDisplayRate: Double,
): String = when {
    edge.usdValue >= 1.0 -> PriceFormatter.formatCompactDisplay(edge.usdValue, displayCurrency, usdToDisplayRate)
    edge.solAmount >= 0.001 -> "${String.format(Locale.US, "%.2f", edge.solAmount)} SOL"
    else -> "${edge.txCount} tx"
}

private fun Paint.fitToBubble(
    text: String,
    maxWidthPx: Float,
    baseSizePx: Float,
    minSizePx: Float,
) {
    textSize = baseSizePx
    val measured = measureText(text)
    if (measured > maxWidthPx && measured > 0f) {
        textSize = (baseSizePx * (maxWidthPx / measured)).coerceAtLeast(minSizePx)
    }
}

private fun compactBubbleLabel(raw: String, radiusPx: Float): String {
    val clean = raw.trim()
    if (clean.equals("LP Pool", ignoreCase = true)) return "LP"
    if (clean.contains("...") && clean.length <= 14) {
        return clean.substringBefore("...").take(4)
    }
    val firstWord = clean.substringBefore(' ').trim()
    val maxChars = when {
        radiusPx >= 86f -> 8
        radiusPx >= 64f -> 7
        else -> 5
    }
    if (clean.length <= maxChars) return clean
    if (firstWord.length in 2..maxChars) return firstWord
    return firstWord.take(maxChars)
}

internal fun copyToClipboard(ctx: Context, value: String) {
    VigilClipboard.copy(ctx, "Solana address", value)
}

internal fun openSolscanAddress(ctx: Context, address: String, network: String) {
    val suffix = if (network.equals("devnet", ignoreCase = true)) "?cluster=devnet" else ""
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://solscan.io/account/$address$suffix")))
    }
}
