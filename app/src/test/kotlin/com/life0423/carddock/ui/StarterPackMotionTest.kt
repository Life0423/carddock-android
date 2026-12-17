package com.life0423.carddock.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验证整张卡的裁剪范围，避免以后调整裂缝位置时漏掉卡头或卡尾。 */
class StarterPackMotionTest {
    @Test fun allPaperIsAccountedForBeforeThePiecesSeparate() {
        checkCoverage(paperPieces())
        checkCoverage(radialPieces())
    }

    private fun checkCoverage(pieces: List<List<Offset>>) {
        var area = 0f
        assertTrue(pieces.size > 2)
        for (points in pieces) {
            var twiceArea = 0f
            for ((a, b) in (points + points.first()).zipWithNext()) {
                assertTrue(a.x in 0f..1f && a.y in 0f..1f)
                twiceArea += a.x * b.y - b.x * a.y
            }
            assertTrue(twiceArea > 0f)
            area += twiceArea / 2
        }
        assertEquals(1f, area, .00001f)
    }

    @Test fun neighboringPiecesShareTheSameTornEdgeInReverse() {
        checkEdges(paperPieces())
        checkEdges(radialPieces())
    }

    private fun checkEdges(pieces: List<List<Offset>>) {
        val edges = pieces.flatMap { (it + it.first()).zipWithNext() }
        val perimeter = mutableListOf<Pair<Offset, Offset>>()
        for ((a, b) in edges) {
            val side = a.x == b.x && (a.x == 0f || a.x == 1f)
            val end = a.y == b.y && (a.y == 0f || a.y == 1f)
            if (side || end) perimeter.add(a to b)
            else assertEquals(1, edges.count { it.first == b && it.second == a })
        }
        assertEquals(4f, perimeter.map { (a, b) -> (a - b).getDistance() }.sum(), .00001f)
    }
}
