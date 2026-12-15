package com.vigilseeker.app.util

import com.vigilseeker.app.data.FlowDirectionKind
import com.vigilseeker.app.data.TokenClusterEdge
import com.vigilseeker.app.data.TokenClusterNode
import com.vigilseeker.app.data.WalletFlowEdge
import com.vigilseeker.app.data.WalletFlowNode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class PositionedBubble(
    val id: String,
    val x: Float,
    val y: Float,
    val radius: Float,
)

enum class GraphOrientationMode {
    PORTRAIT,
    SQUARE,
    LANDSCAPE,
}

data class GraphFitTransform(
    val scale: Float,
    val panX: Float,
    val panY: Float,
)

data class GraphLayoutSolution(
    val bubbles: Map<String, PositionedBubble>,
    val worldWidth: Float,
    val worldHeight: Float,
    val orientation: GraphOrientationMode,
    val fitTransform: GraphFitTransform,
)

data class HullPoint(val x: Float, val y: Float)

/**
 * Pure, deterministic, aspect-ratio-adaptive graph physics engine for:
 * 1. Multi-Hop Wallet Source & Flow Networks (Hop 0 -> Hop 1 -> Hop 2+, horizontal in 16:9/4:3, vertical in 9:16, radial in 1:1)
 * 2. Dense Top-30+ Token Holder Cluster Constellations (Bubblemaps-style area packing + ForceAtlas repulsion + convex hull membranes)
 * 3. Live Interactive Node Dragging + Auto Fit-to-Bounds Camera Framing across every screen aspect ratio.
 */
object BubbleGraphLayoutEngine {

    fun orientationFor(width: Float, height: Float): GraphOrientationMode {
        if (width <= 0f || height <= 0f) return GraphOrientationMode.SQUARE
        val aspect = width / height
        return when {
            aspect >= 1.20f -> GraphOrientationMode.LANDSCAPE
            aspect <= 0.84f -> GraphOrientationMode.PORTRAIT
            else -> GraphOrientationMode.SQUARE
        }
    }

    /**
     * Computes exact initial camera scale & pan offset so the bounding box of all bubbles
     * fills ~88% of any viewport (9:16, 1:1, 4:3, 16:9) without clipping or wasted margin.
     */
    fun computeFitTransform(
        bubbles: Collection<PositionedBubble>,
        viewportWidth: Float,
        viewportHeight: Float,
        worldWidth: Float = viewportWidth,
        worldHeight: Float = viewportHeight,
        paddingFraction: Float = 0.06f,
        safeTopPx: Float = 0f,
        safeBottomPx: Float = 0f,
        safeLeftPx: Float = 0f,
        safeRightPx: Float = 0f,
    ): GraphFitTransform {
        if (bubbles.isEmpty() || viewportWidth <= 0f || viewportHeight <= 0f) {
            return GraphFitTransform(1f, 0f, 0f)
        }
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (b in bubbles) {
            if (b.x - b.radius < minX) minX = b.x - b.radius
            if (b.x + b.radius > maxX) maxX = b.x + b.radius
            if (b.y - b.radius < minY) minY = b.y - b.radius
            if (b.y + b.radius > maxY) maxY = b.y + b.radius
        }
        val boxW = (maxX - minX).coerceAtLeast(1f)
        val boxH = (maxY - minY).coerceAtLeast(1f)
        val innerW = (viewportWidth - safeLeftPx - safeRightPx).coerceAtLeast(viewportWidth * 0.40f)
        val innerH = (viewportHeight - safeTopPx - safeBottomPx).coerceAtLeast(viewportHeight * 0.40f)
        val availW = innerW * (1f - paddingFraction * 2f)
        val availH = innerH * (1f - paddingFraction * 2f)
        val fitScale = min(availW / boxW, availH / boxH).coerceIn(0.32f, 1.45f)

        val worldCx = worldWidth * 0.5f
        val worldCy = worldHeight * 0.5f
        val boxCx = (minX + maxX) * 0.5f
        val boxCy = (minY + maxY) * 0.5f

        val viewCx = viewportWidth * 0.5f
        val viewCy = viewportHeight * 0.5f
        val safeCenterX = safeLeftPx + innerW * 0.5f
        val safeCenterY = safeTopPx + innerH * 0.5f

        // toScreen(x) = viewCx + (x - worldCx) * scale + panX -> want toScreen(boxCx) == safeCenterX
        val panX = (safeCenterX - viewCx) - (boxCx - worldCx) * fitScale
        val panY = (safeCenterY - viewCy) - (boxCy - worldCy) * fitScale
        return GraphFitTransform(fitScale, panX, panY)
    }

    /**
     * Aspect-adaptive multi-hop Wallet Flow layout (supports 1 to 50+ nodes across Hop 0, 1, 2, 3+).
     */
    fun solveResponsiveWalletFlowLayout(
        nodes: List<WalletFlowNode>,
        edges: List<WalletFlowEdge>,
        viewportWidth: Float,
        viewportHeight: Float,
        safeTopPx: Float = 0f,
        safeBottomPx: Float = 0f,
        safeLeftPx: Float = 0f,
        safeRightPx: Float = 0f,
    ): GraphLayoutSolution {
        val orientation = orientationFor(viewportWidth, viewportHeight)
        if (nodes.isEmpty() || viewportWidth <= 0f || viewportHeight <= 0f) {
            return GraphLayoutSolution(emptyMap(), viewportWidth, viewportHeight, orientation, GraphFitTransform(1f, 0f, 0f))
        }

        // Expand virtual world space smoothly when dense multi-hop graphs (>10 nodes) are present
        val densityScale = (1f + ((nodes.size - 8).coerceAtLeast(0) * 0.042f)).coerceIn(1f, 1.75f)
        val worldW = viewportWidth * densityScale
        val worldH = viewportHeight * densityScale
        val cx = worldW * 0.5f
        val cy = worldH * 0.5f
        val baseDim = min(viewportWidth, viewportHeight)

        val targetRadius = (baseDim * 0.112f).coerceIn(36f, 118f)
        val hop1MinR = (baseDim * 0.064f).coerceIn(24f, 66f)
        val hop1MaxR = (baseDim * 0.095f).coerceIn(32f, 94f)
        val hop2MinR = (baseDim * 0.052f).coerceIn(20f, 54f)
        val hop2MaxR = (baseDim * 0.072f).coerceIn(26f, 70f)

        val target = nodes.firstOrNull { it.direction == FlowDirectionKind.TARGET || it.hop == 0 } ?: nodes.first()
        val hop1Nodes = nodes.filter { it.id != target.id && it.hop <= 1 }
        val hop2Nodes = nodes.filter { it.id != target.id && it.hop >= 2 }

        val hop1Sources = hop1Nodes.filter { it.direction == FlowDirectionKind.SOURCE || it.isPrimaryFunder }
        val hop1SourceIds = hop1Sources.map { it.id }.toHashSet()
        val hop1Dests = hop1Nodes.filterNot { it.id in hop1SourceIds }

        class Body(
            val node: WalletFlowNode,
            var x: Float,
            var y: Float,
            val r: Float,
            val fixed: Boolean,
            var vx: Float = 0f,
            var vy: Float = 0f,
        )

        val bodies = ArrayList<Body>(nodes.size)
        bodies += Body(target, cx, cy, targetRadius, fixed = true)

        fun radiusFor(n: WalletFlowNode): Float {
            val w = n.weight.coerceIn(0f, 1f)
            return if (n.hop >= 2) {
                hop2MinR + (hop2MaxR - hop2MinR) * w
            } else {
                hop1MinR + (hop1MaxR - hop1MinR) * w
            }
        }

        when (orientation) {
            GraphOrientationMode.LANDSCAPE -> {
                // Horizontal 5-column river: Hop-2 Sources | Hop-1 Sources | Target | Hop-1 Outflows | Hop-2 Sinks
                fun placeColumn(list: List<WalletFlowNode>, xNorm: Float, staggerSign: Float) {
                    val count = list.size
                    if (count == 0) return
                    val spanY = worldH * 0.78f
                    list.forEachIndexed { idx, n ->
                        val frac = if (count == 1) 0.5f else idx.toFloat() / (count - 1).toFloat()
                        val py = cy - spanY * 0.5f + spanY * frac
                        val stagger = if (count >= 4 && idx % 2 == 1) staggerSign * worldW * 0.045f else 0f
                        bodies += Body(n, worldW * xNorm + stagger, py, radiusFor(n), fixed = false)
                    }
                }
                placeColumn(hop1Sources, 0.30f, -1f)
                placeColumn(hop1Dests, 0.70f, 1f)
            }

            GraphOrientationMode.PORTRAIT -> {
                // Vertical 5-tier cascade: Hop-2 Sources (top) -> Hop-1 Sources -> Target -> Hop-1 Outflows -> Hop-2 Sinks (bottom)
                fun placeRow(list: List<WalletFlowNode>, yNorm: Float, staggerSign: Float) {
                    val count = list.size
                    if (count == 0) return
                    val spanX = worldW * 0.78f
                    list.forEachIndexed { idx, n ->
                        val frac = if (count == 1) 0.5f else idx.toFloat() / (count - 1).toFloat()
                        val px = cx - spanX * 0.5f + spanX * frac
                        val stagger = if (count >= 4 && idx % 2 == 1) staggerSign * worldH * 0.042f else 0f
                        bodies += Body(n, px, worldH * yNorm + stagger, radiusFor(n), fixed = false)
                    }
                }
                placeRow(hop1Sources, 0.30f, -1f)
                placeRow(hop1Dests, 0.70f, 1f)
            }

            GraphOrientationMode.SQUARE -> {
                // Balanced radial constellation: Sources on left-top arc, Destinations on right-bottom arc
                fun placeArc(list: List<WalletFlowNode>, startDeg: Double, endDeg: Double) {
                    val count = list.size
                    if (count == 0) return
                    val rx = worldW * 0.27f
                    val ry = worldH * 0.27f
                    list.forEachIndexed { idx, n ->
                        val frac = if (count == 1) 0.5 else idx.toDouble() / (count - 1).toDouble()
                        val rad = Math.toRadians(startDeg + (endDeg - startDeg) * frac)
                        val stagger = if (count >= 5 && idx % 2 == 1) 0.84f else 1.0f
                        bodies += Body(
                            n,
                            cx + cos(rad).toFloat() * rx * stagger,
                            cy + sin(rad).toFloat() * ry * stagger,
                            radiusFor(n),
                            fixed = false,
                        )
                    }
                }
                placeArc(hop1Sources, 118.0, 242.0)
                placeArc(hop1Dests, -62.0, 62.0)
            }
        }

        // Place Hop-2+ nodes cleanly fanned outward from their Hop-1 parent along the flow axis
        val placedMap = bodies.associateBy { it.node.id }
        val childrenByParent = hop2Nodes.groupBy { node ->
            node.parentId
                ?: edges.firstOrNull { it.fromId == node.id && placedMap.containsKey(it.toId) }?.toId
                ?: edges.firstOrNull { it.toId == node.id && placedMap.containsKey(it.fromId) }?.fromId
                ?: target.id
        }

        for ((parentId, children) in childrenByParent) {
            val parent = placedMap[parentId] ?: placedMap[target.id]!!
            val baseAngle = atan2((parent.y - cy).toDouble(), (parent.x - cx).toDouble())
            val hopDist = (parent.r + hop2MaxR) * 1.95f + baseDim * 0.07f
            val spreadRad = if (children.size <= 1) 0.0 else min(1.35, children.size * 0.42)
            children.forEachIndexed { idx, child ->
                val frac = if (children.size == 1) 0.0 else (idx.toDouble() / (children.size - 1).toDouble()) - 0.5
                val ang = baseAngle + frac * spreadRad
                val px = parent.x + cos(ang).toFloat() * hopDist
                val py = parent.y + sin(ang).toFloat() * hopDist
                bodies += Body(child, px, py, radiusFor(child), fixed = false)
            }
        }

        val bodyById = bodies.associateBy { it.node.id }
        val minGap = (baseDim * 0.026f).coerceIn(14f, 34f)
        val pad = (baseDim * 0.032f).coerceIn(16f, 36f)

        // Force-directed refinement: keep edge lengths crisp, honor aspect orientation, strictly forbid overlap
        repeat(48) { step ->
            val cooling = 1f - (step / 56f)

            for (edge in edges) {
                val a = bodyById[edge.fromId] ?: continue
                val b = bodyById[edge.toId] ?: continue
                val dx = b.x - a.x
                val dy = b.y - a.y
                val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                val targetLen = a.r + b.r + minGap + if (edge.hop >= 2) baseDim * 0.055f else baseDim * 0.11f
                val force = (dist - targetLen) * 0.055f * cooling
                val fx = (dx / dist) * force
                val fy = (dy / dist) * force
                if (!a.fixed) { a.vx += fx; a.vy += fy }
                if (!b.fixed) { b.vx -= fx; b.vy -= fy }
            }

            // Pairwise repulsion & separation
            for (i in bodies.indices) {
                for (j in i + 1 until bodies.size) {
                    val a = bodies[i]
                    val b = bodies[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                    val desired = a.r + b.r + minGap
                    if (dist < desired) {
                        val push = (desired - dist) * 0.54f
                        val ux = dx / dist
                        val uy = dy / dist
                        when {
                            a.fixed && !b.fixed -> { b.x += ux * push * 1.8f; b.y += uy * push * 1.8f }
                            !a.fixed && b.fixed -> { a.x -= ux * push * 1.8f; a.y -= uy * push * 1.8f }
                            !a.fixed && !b.fixed -> {
                                a.x -= ux * push; a.y -= uy * push
                                b.x += ux * push; b.y += uy * push
                            }
                        }
                    } else if (dist < desired + baseDim * 0.08f) {
                        val repel = 0.55f * cooling
                        val ux = dx / dist
                        val uy = dy / dist
                        if (!a.fixed) { a.vx -= ux * repel; a.vy -= uy * repel }
                        if (!b.fixed) { b.vx += ux * repel; b.vy += uy * repel }
                    }
                }
            }

            for (b in bodies) {
                if (!b.fixed) {
                    b.x += b.vx
                    b.y += b.vy
                    b.vx *= 0.62f
                    b.vy *= 0.62f
                    b.x = b.x.coerceIn(b.r + pad, (worldW - b.r - pad).coerceAtLeast(b.r + pad))
                    b.y = b.y.coerceIn(b.r + pad, (worldH - b.r - pad).coerceAtLeast(b.r + pad))
                }
            }
        }

        // Final hard non-overlap pass
        repeat(24) {
            for (i in bodies.indices) {
                for (j in i + 1 until bodies.size) {
                    val a = bodies[i]
                    val b = bodies[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                    val desired = a.r + b.r + minGap
                    if (dist < desired) {
                        val push = (desired - dist) * 0.54f
                        val ux = dx / dist
                        val uy = dy / dist
                        when {
                            a.fixed && !b.fixed -> { b.x += ux * push * 1.8f; b.y += uy * push * 1.8f }
                            !a.fixed && b.fixed -> { a.x -= ux * push * 1.8f; a.y -= uy * push * 1.8f }
                            !a.fixed && !b.fixed -> {
                                a.x -= ux * push; a.y -= uy * push
                                b.x += ux * push; b.y += uy * push
                            }
                        }
                    }
                }
            }
            for (b in bodies) {
                if (!b.fixed) {
                    b.x = b.x.coerceIn(b.r + pad, (worldW - b.r - pad).coerceAtLeast(b.r + pad))
                    b.y = b.y.coerceIn(b.r + pad, (worldH - b.r - pad).coerceAtLeast(b.r + pad))
                }
            }
        }

        val bubbles = bodies.associate { it.node.id to PositionedBubble(it.node.id, it.x, it.y, it.r) }
        val fit = computeFitTransform(
            bubbles = bubbles.values,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            worldWidth = worldW,
            worldHeight = worldH,
            paddingFraction = 0.05f,
            safeTopPx = safeTopPx,
            safeBottomPx = safeBottomPx,
            safeLeftPx = safeLeftPx,
            safeRightPx = safeRightPx,
        )
        return GraphLayoutSolution(bubbles, worldW, worldH, orientation, fit)
    }

    /**
     * Backward-compatible viewport-constrained Wallet Flow layout (used by compact cards & unit tests).
     */
    fun solveWalletFlowLayout(
        nodes: List<WalletFlowNode>,
        width: Float,
        height: Float,
    ): Map<String, PositionedBubble> {
        if (nodes.isEmpty() || width <= 0f || height <= 0f) return emptyMap()
        val cx = width * 0.5f
        val cy = height * 0.5f
        val minDim = min(width, height)
        val targetRadius = (minDim * 0.115f).coerceAtLeast(28f)
        val minRadius = (minDim * 0.065f).coerceAtLeast(18f)
        val maxRadius = (minDim * 0.098f).coerceAtLeast(24f)

        val target = nodes.firstOrNull { it.direction == FlowDirectionKind.TARGET } ?: nodes.first()
        val others = nodes.filterNot { it.id == target.id }
        val leftSources = others.filter { it.direction == FlowDirectionKind.SOURCE || it.isPrimaryFunder }
        val leftIds = leftSources.map { it.id }.toHashSet()
        val rightTargets = others.filterNot { it.id in leftIds }

        class MutablePos(val id: String, var x: Float, var y: Float, val r: Float, val fixed: Boolean)
        val items = ArrayList<MutablePos>(nodes.size)
        items += MutablePos(target.id, cx, cy, targetRadius, fixed = true)

        fun placeArc(list: List<WalletFlowNode>, startDeg: Double, endDeg: Double) {
            if (list.isEmpty()) return
            val count = list.size
            val rxBase = width * 0.36f
            val ryBase = height * 0.37f
            list.forEachIndexed { idx, node ->
                val frac = if (count == 1) 0.5 else idx.toDouble() / (count - 1).toDouble()
                val angleRad = Math.toRadians(startDeg + (endDeg - startDeg) * frac)
                val stagger = if (count >= 4 && idx % 2 == 1) 0.80f else 1.0f
                val r = (minRadius + (maxRadius - minRadius) * node.weight.coerceIn(0f, 1f))
                items += MutablePos(node.id, cx + cos(angleRad).toFloat() * rxBase * stagger, cy + sin(angleRad).toFloat() * ryBase * stagger, r, fixed = false)
            }
        }
        placeArc(leftSources, 122.0, 238.0)
        placeArc(rightTargets, -58.0, 58.0)

        val pad = (minDim * 0.036f).coerceAtLeast(12f)
        val minGap = (minDim * 0.026f).coerceAtLeast(10f)
        repeat(36) {
            for (i in items.indices) {
                for (j in i + 1 until items.size) {
                    val a = items[i]
                    val b = items[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                    val desired = a.r + b.r + minGap
                    if (dist < desired) {
                        val push = (desired - dist) * 0.55f
                        val ux = dx / dist
                        val uy = dy / dist
                        when {
                            a.fixed && !b.fixed -> { b.x += ux * push * 1.8f; b.y += uy * push * 1.8f }
                            !a.fixed && b.fixed -> { a.x -= ux * push * 1.8f; a.y -= uy * push * 1.8f }
                            !a.fixed && !b.fixed -> { a.x -= ux * push; a.y -= uy * push; b.x += ux * push; b.y += uy * push }
                        }
                    }
                }
            }
            for (p in items) {
                if (!p.fixed) {
                    p.x = p.x.coerceIn(p.r + pad, (width - p.r - pad).coerceAtLeast(p.r + pad))
                    p.y = p.y.coerceIn(p.r + pad, (height - p.r - pad).coerceAtLeast(p.r + pad))
                }
            }
        }
        return items.associate { it.id to PositionedBubble(it.id, it.x, it.y, it.r) }
    }

    /**
     * Aspect-adaptive Bubblemaps-style Token Holder Cluster layout (handles 8 to 40+ holders smoothly!).
     */
    fun solveResponsiveTokenClusterLayout(
        nodes: List<TokenClusterNode>,
        edges: List<TokenClusterEdge>,
        viewportWidth: Float,
        viewportHeight: Float,
        safeTopPx: Float = 0f,
        safeBottomPx: Float = 0f,
        safeLeftPx: Float = 0f,
        safeRightPx: Float = 0f,
    ): GraphLayoutSolution {
        val orientation = orientationFor(viewportWidth, viewportHeight)
        if (nodes.isEmpty() || viewportWidth <= 0f || viewportHeight <= 0f) {
            return GraphLayoutSolution(emptyMap(), viewportWidth, viewportHeight, orientation, GraphFitTransform(1f, 0f, 0f))
        }

        // Expand world proportionally when 16–36 holders are present so every single bubble has generous size
        val densityScale = when {
            nodes.size >= 28 -> 1.62f
            nodes.size >= 20 -> 1.44f
            nodes.size >= 14 -> 1.24f
            else -> 1.0f
        }
        val worldW = viewportWidth * densityScale
        val worldH = viewportHeight * densityScale
        val cx = worldW * 0.5f
        val cy = worldH * 0.5f
        val baseDim = min(viewportWidth, viewportHeight)
        val minRadius = (baseDim * 0.056f).coerceIn(22f, 58f)
        val maxRadius = (baseDim * 0.138f).coerceIn(48f, 128f)

        val bubbles = solveClusterBodies(
            nodes = nodes,
            edges = edges,
            worldW = worldW,
            worldH = worldH,
            minRadius = minRadius,
            maxRadius = maxRadius,
            orientation = orientation,
        )
        val fit = computeFitTransform(
            bubbles = bubbles.values,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            worldWidth = worldW,
            worldHeight = worldH,
            paddingFraction = 0.04f,
            safeTopPx = safeTopPx,
            safeBottomPx = safeBottomPx,
            safeLeftPx = safeLeftPx,
            safeRightPx = safeRightPx,
        )
        return GraphLayoutSolution(bubbles, worldW, worldH, orientation, fit)
    }

    fun solveTokenClusterLayout(
        nodes: List<TokenClusterNode>,
        edges: List<TokenClusterEdge>,
        width: Float,
        height: Float,
    ): Map<String, PositionedBubble> {
        if (nodes.isEmpty() || width <= 0f || height <= 0f) return emptyMap()
        val minDim = min(width, height)
        val shrink = if (nodes.size > 16) sqrt(16f / nodes.size.toFloat()) else 1f
        val minRadius = (minDim * 0.068f * shrink).coerceAtLeast(16f)
        val maxRadius = (minDim * 0.130f * shrink).coerceAtLeast(28f)
        return solveClusterBodies(
            nodes = nodes,
            edges = edges,
            worldW = width,
            worldH = height,
            minRadius = minRadius,
            maxRadius = maxRadius,
            orientation = orientationFor(width, height),
        )
    }

    private fun solveClusterBodies(
        nodes: List<TokenClusterNode>,
        edges: List<TokenClusterEdge>,
        worldW: Float,
        worldH: Float,
        minRadius: Float,
        maxRadius: Float,
        orientation: GraphOrientationMode,
    ): Map<String, PositionedBubble> {
        val cx = worldW * 0.5f
        val cy = worldH * 0.5f
        val minDim = min(worldW, worldH)

        class Body(
            val node: TokenClusterNode,
            var x: Float,
            var y: Float,
            val r: Float,
            var vx: Float = 0f,
            var vy: Float = 0f,
        )

        val clusterIds = nodes.mapNotNull { it.clusterId }.distinct().sorted()
        val clusterAnchorById = HashMap<Int, Pair<Float, Float>>()
        if (clusterIds.isNotEmpty()) {
            val anchorRx = if (clusterIds.size == 1) 0f else worldW * 0.23f
            val anchorRy = if (clusterIds.size == 1) 0f else worldH * 0.21f
            clusterIds.forEachIndexed { idx, cid ->
                val ang = -PI / 2.0 + (2.0 * PI * idx / clusterIds.size)
                clusterAnchorById[cid] = (cx + cos(ang).toFloat() * anchorRx) to (cy + sin(ang).toFloat() * anchorRy)
            }
        }

        val unlinkedWallets = nodes.filter { it.clusterId == null && !it.excludedFromRisk }
        val excludedNodes = nodes.filter { it.excludedFromRisk }
        val clusterMemberIndex = HashMap<Int, Int>()

        // Stretch elliptical constellation along the longer axis so 16:9 & 9:16 fill their canvas naturally
        val aspectX = if (orientation == GraphOrientationMode.LANDSCAPE) 0.41f else if (orientation == GraphOrientationMode.PORTRAIT) 0.36f else 0.38f
        val aspectY = if (orientation == GraphOrientationMode.PORTRAIT) 0.41f else if (orientation == GraphOrientationMode.LANDSCAPE) 0.36f else 0.38f

        val bodies = ArrayList<Body>(nodes.size)
        for (node in nodes) {
            val r = (minRadius + (maxRadius - minRadius) * node.weight.coerceIn(0f, 1f))
            val (initX, initY) = when {
                node.clusterId != null -> {
                    val anchor = clusterAnchorById[node.clusterId] ?: (cx to cy)
                    val localIdx = clusterMemberIndex.getOrDefault(node.clusterId, 0)
                    clusterMemberIndex[node.clusterId] = localIdx + 1
                    val subAngle = localIdx * 2.15 + node.clusterId * 0.9
                    val subDist = minDim * 0.135f + localIdx * (minDim * 0.022f)
                    (anchor.first + cos(subAngle).toFloat() * subDist) to
                        (anchor.second + sin(subAngle).toFloat() * subDist)
                }
                node.excludedFromRisk -> {
                    val idx = excludedNodes.indexOfFirst { it.id == node.id }.coerceAtLeast(0)
                    val total = max(1, excludedNodes.size)
                    // Place LP / Vault / Burn along outer rim (bottom arc in portrait/square, right arc in landscape)
                    val (startDeg, endDeg) = if (orientation == GraphOrientationMode.LANDSCAPE) -48.0 to 48.0 else 36.0 to 144.0
                    val frac = if (total == 1) 0.5 else idx.toDouble() / (total - 1).toDouble()
                    val rad = Math.toRadians(startDeg + (endDeg - startDeg) * frac)
                    (cx + cos(rad).toFloat() * worldW * aspectX) to (cy + sin(rad).toFloat() * worldH * aspectY)
                }
                else -> {
                    val idx = unlinkedWallets.indexOfFirst { it.id == node.id }.coerceAtLeast(0)
                    val total = max(1, unlinkedWallets.size)
                    // Phyllotaxis golden-angle packing: largest bubbles near center, smaller holders spiralling outward
                    val rad = idx * 2.3999632 + 0.35
                    val norm = sqrt((idx + 0.5f) / total.toFloat())
                    val ringScale = if (clusterIds.isEmpty()) {
                        0.08f + norm * 0.88f
                    } else {
                        0.48f + norm * 0.48f
                    }
                    (cx + cos(rad).toFloat() * worldW * aspectX * ringScale) to
                        (cy + sin(rad).toFloat() * worldH * aspectY * ringScale)
                }
            }
            bodies += Body(node, initX, initY, r)
        }

        val bodyById = bodies.associateBy { it.node.id }
        val pad = (minDim * 0.032f).coerceAtLeast(12f)
        val minGap = (minDim * 0.020f).coerceAtLeast(10f)
        // Give connected cluster orbs an unmistakable visible bridge gap so connecting lines are never hidden under orb rims
        val clusterBridgeGap = (minGap + minDim * 0.056f).coerceAtLeast(minGap + 28f)

        repeat(72) { step ->
            val cooling = 1f - (step / 80f)

            for (edge in edges) {
                val a = bodyById[edge.fromId] ?: continue
                val b = bodyById[edge.toId] ?: continue
                val dx = b.x - a.x
                val dy = b.y - a.y
                val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                val targetLen = a.r + b.r + clusterBridgeGap + minDim * 0.012f
                val force = (dist - targetLen) * 0.09f * cooling
                val fx = (dx / dist) * force
                val fy = (dy / dist) * force
                a.vx += fx; a.vy += fy
                b.vx -= fx; b.vy -= fy
            }

            for (b in bodies) {
                val (gx, gy) = when {
                    b.node.clusterId != null -> clusterAnchorById[b.node.clusterId] ?: (cx to cy)
                    b.node.excludedFromRisk -> {
                        if (orientation == GraphOrientationMode.LANDSCAPE) (worldW * 0.86f) to cy else cx to (worldH * 0.86f)
                    }
                    else -> cx to cy
                }
                val pull = if (b.node.clusterId != null) 0.024f else 0.012f
                b.vx += (gx - b.x) * pull * cooling
                b.vy += (gy - b.y) * pull * cooling
            }

            for (i in bodies.indices) {
                for (j in i + 1 until bodies.size) {
                    val a = bodies[i]
                    val b = bodies[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                    val sameCluster = a.node.clusterId != null && a.node.clusterId == b.node.clusterId
                    val desired = a.r + b.r + if (sameCluster) clusterBridgeGap else (minGap + minDim * 0.014f)
                    if (dist < desired) {
                        val push = (desired - dist) * 0.52f
                        val ux = dx / dist
                        val uy = dy / dist
                        a.x -= ux * push; a.y -= uy * push
                        b.x += ux * push; b.y += uy * push
                    } else if (!sameCluster && dist < desired + minDim * 0.055f) {
                        val repel = 0.55f * cooling
                        val ux = dx / dist
                        val uy = dy / dist
                        a.vx -= ux * repel; a.vy -= uy * repel
                        b.vx += ux * repel; b.vy += uy * repel
                    }
                }
            }

            // Keep independent / foreign bubbles cleanly outside each connected cluster's membrane so no
            // unlinked bubble ever intrudes across a cluster's connecting bridge or triangle interior.
            if (clusterIds.isNotEmpty()) {
                for (cid in clusterIds) {
                    val members = bodies.filter { it.node.clusterId == cid }
                    if (members.size < 2) continue
                    var mx = 0f
                    var my = 0f
                    for (m in members) {
                        mx += m.x
                        my += m.y
                    }
                    mx /= members.size
                    my /= members.size
                    var cr = 0f
                    for (m in members) {
                        val d = hypot(m.x - mx, m.y - my) + m.r
                        if (d > cr) cr = d
                    }
                    val keepOutR = cr + minGap * 1.15f
                    for (b in bodies) {
                        if (b.node.clusterId == cid) continue
                        val dx = b.x - mx
                        val dy = b.y - my
                        val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                        val desiredOut = keepOutR + b.r
                        if (dist < desiredOut) {
                            val push = (desiredOut - dist) * 0.42f
                            b.x += (dx / dist) * push
                            b.y += (dy / dist) * push
                        }
                    }
                }
            }

            for (b in bodies) {
                b.x += b.vx; b.y += b.vy
                b.vx *= 0.64f; b.vy *= 0.64f
                b.x = b.x.coerceIn(b.r + pad, (worldW - b.r - pad).coerceAtLeast(b.r + pad))
                b.y = b.y.coerceIn(b.r + pad, (worldH - b.r - pad).coerceAtLeast(b.r + pad))
            }
        }

        repeat(28) {
            for (i in bodies.indices) {
                for (j in i + 1 until bodies.size) {
                    val a = bodies[i]
                    val b = bodies[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                    val sameCluster = a.node.clusterId != null && a.node.clusterId == b.node.clusterId
                    val desired = a.r + b.r + if (sameCluster) clusterBridgeGap else minGap
                    if (dist < desired) {
                        val push = (desired - dist) * 0.52f
                        val ux = dx / dist
                        val uy = dy / dist
                        a.x -= ux * push; a.y -= uy * push
                        b.x += ux * push; b.y += uy * push
                    }
                }
            }
            for (b in bodies) {
                b.x = b.x.coerceIn(b.r + pad, (worldW - b.r - pad).coerceAtLeast(b.r + pad))
                b.y = b.y.coerceIn(b.r + pad, (worldH - b.r - pad).coerceAtLeast(b.r + pad))
            }
        }

        return bodies.associate { it.node.id to PositionedBubble(it.node.id, it.x, it.y, it.r) }
    }

    /**
     * Live tactile node drag: moves [draggedId] to ([newX], [newY]) and smoothly separates overlapping neighbors.
     */
    fun dragBubbleWithSeparation(
        current: Map<String, PositionedBubble>,
        draggedId: String,
        newX: Float,
        newY: Float,
        minGapPx: Float = 14f,
    ): Map<String, PositionedBubble> {
        val target = current[draggedId] ?: return current
        val mutable = current.mapValues { (_, v) ->
            floatArrayOf(v.x, v.y, v.radius)
        }.toMutableMap()
        mutable[draggedId] = floatArrayOf(newX, newY, target.radius)

        val keys = mutable.keys.toList()
        repeat(5) {
            for (i in keys.indices) {
                val idA = keys[i]
                val a = mutable[idA]!!
                for (j in i + 1 until keys.size) {
                    val idB = keys[j]
                    val b = mutable[idB]!!
                    val dx = b[0] - a[0]
                    val dy = b[1] - a[1]
                    val rawDist = hypot(dx, dy)
                    val desired = a[2] + b[2] + minGapPx
                    if (rawDist < desired) {
                        val ux = if (rawDist < 0.1f) 1f else dx / rawDist
                        val uy = if (rawDist < 0.1f) 0f else dy / rawDist
                        val push = (desired - rawDist) * 0.55f
                        when {
                            idA == draggedId -> { b[0] += ux * push * 1.8f; b[1] += uy * push * 1.8f }
                            idB == draggedId -> { a[0] -= ux * push * 1.8f; a[1] -= uy * push * 1.8f }
                            else -> {
                                a[0] -= ux * push * 0.6f; a[1] -= uy * push * 0.6f
                                b[0] += ux * push * 0.6f; b[1] += uy * push * 0.6f
                            }
                        }
                    }
                }
            }
        }
        return mutable.mapValues { (id, arr) -> PositionedBubble(id, arr[0], arr[1], arr[2]) }
    }

    /**
     * Monotone-chain Convex Hull around padded bubble circumferences: produces silky organic
     * cluster membranes wrapping linked insider wallets instead of crude bounding circles.
     */
    fun computeClusterHull(
        members: List<PositionedBubble>,
        paddingPx: Float = 22f,
    ): List<HullPoint> {
        if (members.size < 2) return emptyList()
        val samples = ArrayList<HullPoint>(members.size * 12)
        for (b in members) {
            val r = b.radius + paddingPx
            for (k in 0 until 12) {
                val ang = (2.0 * PI * k) / 12.0
                samples += HullPoint(
                    x = b.x + cos(ang).toFloat() * r,
                    y = b.y + sin(ang).toFloat() * r,
                )
            }
        }
        samples.sortWith(compareBy<HullPoint> { it.x }.thenBy { it.y })

        fun cross(o: HullPoint, a: HullPoint, b: HullPoint): Float =
            (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

        val lower = ArrayList<HullPoint>()
        for (p in samples) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = ArrayList<HullPoint>()
        for (i in samples.indices.reversed()) {
            val p = samples[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        if (lower.isNotEmpty()) lower.removeAt(lower.size - 1)
        if (upper.isNotEmpty()) upper.removeAt(upper.size - 1)
        lower.addAll(upper)
        return lower
    }

    fun hitTestBubble(
        bubbles: Collection<PositionedBubble>,
        tapX: Float,
        tapY: Float,
        extraPaddingPx: Float = 14f,
    ): String? {
        var bestId: String? = null
        var bestDist = Float.MAX_VALUE
        for (b in bubbles) {
            val d = hypot(tapX - b.x, tapY - b.y)
            if (d <= b.radius + extraPaddingPx && d < bestDist) {
                bestDist = d
                bestId = b.id
            }
        }
        return bestId
    }
}
