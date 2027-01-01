package com.donghuang.editor

import com.donghuang.editor.ai.Cue
import com.donghuang.editor.editor.core.ClipRange
import com.donghuang.editor.editor.core.CommentaryOverlay
import com.donghuang.editor.editor.core.TimelineState
import com.donghuang.editor.editor.core.cropBounds
import com.donghuang.editor.editor.core.mapRangeToSource
import com.donghuang.editor.editor.core.overlaysAtTime
import com.donghuang.editor.editor.core.overlaysForRange
import com.donghuang.editor.editor.core.partitionRange
import com.donghuang.editor.editor.core.suggestCommentary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipEditorLogicTest {
    @Test
    fun partitionRangeSplitsAtSortedUniqueBoundaries() {
        assertEquals(
            listOf(ClipRange(1_000L, 3_000L), ClipRange(3_000L, 6_000L), ClipRange(6_000L, 9_000L)),
            partitionRange(ClipRange(1_000L, 9_000L), listOf(6_000L, 3_000L, 6_000L, 9_000L))
        )
    }

    @Test
    fun partitionRangeRejectsSegmentsShorterThanMinimum() {
        assertTrue(partitionRange(ClipRange(0L, 4_000L), listOf(500L)).isEmpty())
        assertTrue(partitionRange(ClipRange(9_000L, 8_000L), emptyList()).isEmpty())
    }

    @Test
    fun splitAtPlayheadCreatesSeparateSegments() {
        val initial = TimelineState(ClipRange(0L, 12_000L))
        val splitTwice = initial.splitAt(4_000L).splitAt(8_000L)

        assertEquals(3, splitTwice.segments().size)
        assertEquals(12_000L, splitTwice.segments().sumOf { it.endMs - it.startMs })
    }

    @Test
    fun splitAtPlayheadRejectsBoundariesThatWouldCreateShortSegments() {
        val initial = TimelineState(ClipRange(0L, 3_000L))

        assertEquals(initial, initial.splitAt(500L))
        assertEquals(initial, initial.splitAt(2_500L))
    }

    @Test
    fun cropBoundsStayInsideSourceAndFollowFocus() {
        val bounds = cropBounds(zoom = 2f, focusX = 0f, focusY = 1f)

        assertEquals(-1f, bounds.left)
        assertEquals(0f, bounds.right)
        assertEquals(-1f, bounds.bottom)
        assertEquals(0f, bounds.top)
    }

    @Test
    fun localSelectionMapsToNonZeroSourceTimelineAndRejectsOutOfClipRange() {
        assertEquals(
            ClipRange(12_500L, 15_000L),
            mapRangeToSource(
                localRange = ClipRange(2_500L, 5_000L),
                sourceStartMs = 10_000L,
                sourceEndMs = 15_000L,
                clipDurationMs = 5_000L
            )
        )
        assertEquals(
            null,
            mapRangeToSource(
                localRange = ClipRange(4_000L, 6_000L),
                sourceStartMs = 10_000L,
                sourceEndMs = 15_000L,
                clipDurationMs = 5_000L
            )
        )
    }

    @Test
    fun localSuggestionsUseTranscriptAndClipTimeline() {
        val suggestions = suggestCommentary(
            listOf(
                Cue(1_000L, 2_500L, "然后结果没想到他笑死了"),
                Cue(8_000L, 9_000L, "应该忽略", "speaker-1")
            ),
            durationMs = 5_000L
        )

        assertEquals(1, suggestions.size)
        assertEquals(1_000L, suggestions.single().startMs)
        assertEquals(2_500L, suggestions.single().endMs)
        assertTrue(suggestions.single().text.startsWith("剧情转折："))
    }

    @Test
    fun overlaysAreClippedAndShiftedToExportedSegment() {
        assertEquals(
            listOf(CommentaryOverlay("note-2-2000", 0L, 1_500L, "重点")),
            overlaysForRange(
                listOf(CommentaryOverlay("note-1", 500L, 1_500L, "外侧"), CommentaryOverlay("note-2", 2_000L, 4_500L, "重点")),
                ClipRange(2_000L, 3_500L)
            )
        )
    }

    @Test
    fun timedTextIsVisibleFromStartInclusiveToEndExclusive() {
        val overlay = CommentaryOverlay("timed", 1_000L, 2_000L, "说明")

        assertEquals(listOf(overlay), overlaysAtTime(listOf(overlay), 1_000L))
        assertTrue(overlaysAtTime(listOf(overlay), 2_000L).isEmpty())
    }
}
