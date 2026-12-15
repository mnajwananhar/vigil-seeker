package com.vigilseeker.app

import com.vigilseeker.app.data.BubbleEntityType
import com.vigilseeker.app.data.FlowDirectionKind
import com.vigilseeker.app.data.HolderLinkKind
import com.vigilseeker.app.data.TokenClusterEdge
import com.vigilseeker.app.data.TokenClusterNode
import com.vigilseeker.app.data.WalletFlowEdge
import com.vigilseeker.app.data.WalletFlowNode
import com.vigilseeker.app.util.BubbleGraphLayoutEngine
import com.vigilseeker.app.util.GraphOrientationMode
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleGraphLayoutEngineTest {

    private fun flowNode(
        id: String,
        direction: FlowDirectionKind,
        entityType: BubbleEntityType = BubbleEntityType.WALLET,
        isPrimaryFunder: Boolean = false,
        weight: Float = 0.6f,
        hop: Int = if (direction == FlowDirectionKind.TARGET) 0 else 1,
        parentId: String? = if (hop == 0) null else "target",
    ) = WalletFlowNode(
        id = id,
        address = id,
        label = id,
        entityType = entityType,
        direction = direction,
        inflowUsd = if (direction == FlowDirectionKind.SOURCE) 300.0 else 0.0,
        outflowUsd = if (direction == FlowDirectionKind.DESTINATION) 200.0 else 0.0,
        inflowSol = if (direction == FlowDirectionKind.SOURCE) 2.0 else 0.0,
        outflowSol = if (direction == FlowDirectionKind.DESTINATION) 1.5 else 0.0,
        txCount = 3,
        weight = weight,
        isPrimaryFunder = isPrimaryFunder,
        isCircular = false,
        lastTxMs = 1_700_000_000_000L,
        sampleSignature = null,
        canTrace = direction != FlowDirectionKind.TARGET,
        hop = hop,
        parentId = parentId,
    )

    private fun clusterNode(
        id: String,
        rank: Int,
        pct: Double,
        weight: Float,
        clusterId: Int? = null,
        entityType: BubbleEntityType = BubbleEntityType.WALLET,
        excluded: Boolean = false,
    ) = TokenClusterNode(
        id = id,
        rank = rank,
        address = id,
        tokenAccountAddress = null,
        label = id,
        entityType = entityType,
        percentage = pct,
        valueUsd = pct * 120.0,
        weight = weight,
        clusterId = clusterId,
        clusterLabel = clusterId?.let { "Cluster ${('A' + it)}" },
        funderAddress = if (clusterId == 0) "FunderX" else null,
        funderLabel = if (clusterId == 0) "FunderX" else null,
        excludedFromRisk = excluded,
    )

    @Test
    fun walletFlowLayout_placesTargetAtCenter_andKeepsZeroOverlapInsideViewport() {
        val nodes = mutableListOf(
            flowNode("target", FlowDirectionKind.TARGET, BubbleEntityType.TARGET, weight = 1f),
        )
        repeat(5) { idx ->
            nodes += flowNode(
                id = "src_$idx",
                direction = FlowDirectionKind.SOURCE,
                entityType = if (idx == 0) BubbleEntityType.CEX else BubbleEntityType.WALLET,
                isPrimaryFunder = idx == 0,
                weight = (1f - idx * 0.16f).coerceIn(0.15f, 1f),
            )
        }
        repeat(5) { idx ->
            nodes += flowNode(
                id = "dst_$idx",
                direction = FlowDirectionKind.DESTINATION,
                entityType = if (idx == 0) BubbleEntityType.DEX else BubbleEntityType.WALLET,
                weight = (0.9f - idx * 0.15f).coerceIn(0.15f, 1f),
            )
        }

        val width = 920f
        val height = 760f
        val layout = BubbleGraphLayoutEngine.solveWalletFlowLayout(nodes, width, height)
        assertEquals(nodes.size, layout.size)

        val target = layout["target"]
        assertNotNull(target)
        assertEquals(width * 0.5f, target!!.x, 0.5f)
        assertEquals(height * 0.5f, target.y, 0.5f)

        val placed = layout.values.toList()
        for (b in placed) {
            assertTrue("Bubble ${b.id} x out of bounds: ${b.x}", b.x >= b.radius && b.x <= width - b.radius)
            assertTrue("Bubble ${b.id} y out of bounds: ${b.y}", b.y >= b.radius && b.y <= height - b.radius)
        }

        for (i in placed.indices) {
            for (j in i + 1 until placed.size) {
                val a = placed[i]
                val b = placed[j]
                val dist = hypot(b.x - a.x, b.y - a.y)
                assertTrue(
                    "Bubbles ${a.id} and ${b.id} overlap (dist=$dist < ${a.radius + b.radius + 4f})",
                    dist >= a.radius + b.radius + 4f,
                )
            }
        }
    }

    @Test
    fun responsiveMultiHopFlowLayout_adaptsAcrossAll4AspectRatios_withZeroOverlap() {
        val nodes = mutableListOf(
            flowNode("target", FlowDirectionKind.TARGET, BubbleEntityType.TARGET, weight = 1f, hop = 0),
        )
        val edges = mutableListOf<WalletFlowEdge>()
        for (i in 0 until 6) {
            val id = "h1_src_$i"
            nodes += flowNode(id, FlowDirectionKind.SOURCE, isPrimaryFunder = i == 0, weight = 0.85f - i * 0.1f, hop = 1)
            edges += WalletFlowEdge(id, "target", "INFLOW", 500.0, 3.0, 4, "SOL", null, hop = 1, weight = 0.7f)
        }
        for (i in 0 until 6) {
            val id = "h1_dst_$i"
            nodes += flowNode(id, FlowDirectionKind.DESTINATION, weight = 0.8f - i * 0.1f, hop = 1)
            edges += WalletFlowEdge("target", id, "OUTFLOW", 400.0, 2.5, 3, "SOL", null, hop = 1, weight = 0.6f)
        }
        for (i in 0 until 9) {
            val parent = if (i < 5) "h1_src_${i % 3}" else "h1_dst_${i % 3}"
            val id = "h2_$i"
            nodes += flowNode(id, if (i < 5) FlowDirectionKind.SOURCE else FlowDirectionKind.DESTINATION, weight = 0.45f, hop = 2, parentId = parent)
            edges += WalletFlowEdge(
                fromId = if (i < 5) id else parent,
                toId = if (i < 5) parent else id,
                direction = if (i < 5) "INFLOW" else "OUTFLOW",
                usdValue = 250.0,
                solAmount = 1.5,
                txCount = 2,
                primarySymbol = "SOL",
                sampleSignature = null,
                hop = 2,
                weight = 0.4f,
            )
        }

        val viewports = listOf(
            Triple(1080f, 1920f, GraphOrientationMode.PORTRAIT), // 9:16
            Triple(1200f, 1200f, GraphOrientationMode.SQUARE),   // 1:1
            Triple(1600f, 1200f, GraphOrientationMode.LANDSCAPE), // 4:3
            Triple(1920f, 1080f, GraphOrientationMode.LANDSCAPE), // 16:9
        )

        for ((vw, vh, expectedOrientation) in viewports) {
            val sol = BubbleGraphLayoutEngine.solveResponsiveWalletFlowLayout(nodes, edges, vw, vh)
            assertEquals("Orientation mismatch for ${vw}x${vh}", expectedOrientation, sol.orientation)
            assertEquals(nodes.size, sol.bubbles.size)
            assertTrue("Fit scale out of range: ${sol.fitTransform.scale}", sol.fitTransform.scale in 0.45f..1.45f)

            val placed = sol.bubbles.values.toList()
            for (i in placed.indices) {
                for (j in i + 1 until placed.size) {
                    val a = placed[i]
                    val b = placed[j]
                    val dist = hypot(b.x - a.x, b.y - a.y)
                    assertTrue(
                        "Overlap on ${vw}x${vh} between ${a.id} and ${b.id}: dist=$dist < ${a.radius + b.radius + 2f}",
                        dist >= a.radius + b.radius + 2f,
                    )
                }
            }
        }
    }

    @Test
    fun responsive32HolderClusterLayout_andConvexHull_zeroOverlapAcrossAspectRatios() {
        val nodes = (1..32).map { idx ->
            val cid = when (idx) {
                in 1..4 -> 1
                in 5..7 -> 2
                else -> null
            }
            val excluded = idx in 30..32
            clusterNode(
                id = "h_$idx",
                rank = idx,
                pct = (9.0 / idx).coerceAtLeast(0.3),
                weight = (1.05f - idx * 0.025f).coerceIn(0.24f, 1.0f),
                clusterId = cid,
                entityType = if (excluded) BubbleEntityType.LP_POOL else BubbleEntityType.WALLET,
                excluded = excluded,
            )
        }
        val edges = listOf(
            TokenClusterEdge("h_1", "h_2", HolderLinkKind.SHARED_FUNDER, "Funded by X", "FunderX", null),
            TokenClusterEdge("h_2", "h_3", HolderLinkKind.SAME_TX_BUNDLE, "Same tx", null, null),
            TokenClusterEdge("h_3", "h_4", HolderLinkKind.DIRECT_TRANSFER, "Direct tx", null, null),
            TokenClusterEdge("h_5", "h_6", HolderLinkKind.SHARED_FUNDER, "Funded by Y", "FunderY", null),
            TokenClusterEdge("h_6", "h_7", HolderLinkKind.SHARED_FUNDER, "Funded by Y", "FunderY", null),
        )

        for ((vw, vh) in listOf(1080f to 1920f, 1200f to 1200f, 1600f to 1200f, 1920f to 1080f)) {
            val sol = BubbleGraphLayoutEngine.solveResponsiveTokenClusterLayout(nodes, edges, vw, vh)
            assertEquals(32, sol.bubbles.size)
            val placed = sol.bubbles.values.toList()
            for (i in placed.indices) {
                for (j in i + 1 until placed.size) {
                    val a = placed[i]
                    val b = placed[j]
                    val dist = hypot(b.x - a.x, b.y - a.y)
                    assertTrue(
                        "32-holder overlap on ${vw}x${vh} (${a.id}, ${b.id}): dist=$dist < ${a.radius + b.radius + 2f}",
                        dist >= a.radius + b.radius + 2f,
                    )
                }
            }
            val cluster1Members = listOf("h_1", "h_2", "h_3", "h_4").mapNotNull { sol.bubbles[it] }
            val hull = BubbleGraphLayoutEngine.computeClusterHull(cluster1Members)
            assertTrue("Expected convex hull polygon with >= 6 vertices", hull.size >= 6)
        }
    }

    @Test
    fun dragBubbleWithSeparation_movesTargetAndPushesNeighborsCleanly() {
        val nodes = listOf(
            flowNode("t", FlowDirectionKind.TARGET, BubbleEntityType.TARGET, weight = 1f),
            flowNode("a", FlowDirectionKind.SOURCE, BubbleEntityType.CEX, isPrimaryFunder = true, weight = 0.8f),
        )
        val initial = BubbleGraphLayoutEngine.solveWalletFlowLayout(nodes, 800f, 680f)
        val target = initial["t"]!!
        // Drag "a" directly onto "t"'s position
        val dragged = BubbleGraphLayoutEngine.dragBubbleWithSeparation(initial, "a", target.x, target.y, minGapPx = 12f)
        val aAfter = dragged["a"]!!
        val tAfter = dragged["t"]!!
        val dist = hypot(tAfter.x - aAfter.x, tAfter.y - aAfter.y)
        assertTrue("Expected dragged bubble & neighbor to separate (dist=$dist)", dist >= aAfter.radius + tAfter.radius + 4f)
    }

    @Test
    fun hitTestBubble_picksNearestWithinTouchTarget_andNullOutside() {
        val nodes = listOf(
            flowNode("t", FlowDirectionKind.TARGET, BubbleEntityType.TARGET, weight = 1f),
            flowNode("s", FlowDirectionKind.SOURCE, BubbleEntityType.CEX, isPrimaryFunder = true, weight = 0.8f),
        )
        val layout = BubbleGraphLayoutEngine.solveWalletFlowLayout(nodes, 800f, 680f)
        val target = layout["t"]!!
        val source = layout["s"]!!

        assertEquals("t", BubbleGraphLayoutEngine.hitTestBubble(layout.values, target.x + 5f, target.y - 4f))
        assertEquals("s", BubbleGraphLayoutEngine.hitTestBubble(layout.values, source.x, source.y))
        assertNull(BubbleGraphLayoutEngine.hitTestBubble(layout.values, 2f, 2f))
    }

    @Test
    fun emptyOrZeroSizeViewport_returnsEmptyMapSafely() {
        assertTrue(BubbleGraphLayoutEngine.solveWalletFlowLayout(emptyList(), 800f, 600f).isEmpty())
        assertTrue(BubbleGraphLayoutEngine.solveTokenClusterLayout(emptyList(), emptyList(), 800f, 600f).isEmpty())
        val single = listOf(flowNode("t", FlowDirectionKind.TARGET, BubbleEntityType.TARGET, weight = 1f))
        assertTrue(BubbleGraphLayoutEngine.solveWalletFlowLayout(single, 0f, 600f).isEmpty())
    }
}
