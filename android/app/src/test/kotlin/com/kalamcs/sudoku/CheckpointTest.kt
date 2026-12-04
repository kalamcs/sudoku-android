// Copyright (c) 2026 Kalam Shah
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.kalamcs.sudoku

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckpointTest {
    private fun game(): Game {
        val givens = checkNotNull(Sudoku.decode(Guide.NAKED_BOARD))
        return Game(Puzzle(Difficulty.EASY, givens, checkNotNull(Sudoku.solve(givens))))
    }

    private fun reopen(game: Game, now: Long = 0): Game =
        checkNotNull(SaveFormat.game(SaveFormat.encode(game, now)))

    @Test fun untouchedPuzzleCanSaveFiveCheckpointsWithoutSelectionOrGameplayMoves() {
        val game = game()
        game.selected = -1
        assertFalse(game.canContinue(0))
        repeat(Game.MAX_CHECKPOINTS) { assertTrue(game.createCheckpoint()) }
        assertFalse(game.canSetCheckpoint)
        assertFalse(game.createCheckpoint())
        assertEquals(listOf("No moves made yet"), game.checkpoints.map { it.description }.distinct())
        assertFalse(game.canUndo)
        assertFalse(game.canRedo)
        assertTrue(game.canContinue(0))

        val saved = reopen(game)
        assertEquals(-1, saved.selected)
        saved.select(2)
        assertTrue(saved.restoreCheckpoint(0))
        assertEquals(-1, saved.selected)
        assertEquals(0, saved.matchingDigit)
        assertFalse(saved.erase())
        assertFalse(saved.enter(4))
        assertTrue(saved.checkpoints.isEmpty())
        assertFalse(saved.canContinue(0))
        assertTrue(saved.createCheckpoint())
    }

    @Test fun recordsSemanticNoteActionsAndIgnoresSelectionModeAndInvalidEdits() {
        val game = game()
        assertTrue(game.createCheckpoint())
        game.select(0)
        assertFalse(game.enter(5))
        game.changeEntryOrder(EntryOrder.DIGIT_FIRST)
        assertFalse(game.tapDigit(4))
        game.notesMode = true
        game.markMistakes()
        game.paused = true
        assertFalse(game.tapCell(2))
        assertFalse(game.restoreCheckpoint(0))
        game.paused = false
        game.select(2)
        assertFalse(game.erase())
        assertFalse(game.enter(0))
        assertEquals("No moves made yet", game.checkpoints.single().description)

        assertTrue(game.tapCell(2))
        assertEquals("Proceeded with adding candidate 4 in R1C3", game.checkpoints.single().description)
        assertTrue(game.createCheckpoint())
        assertTrue(game.tapCell(2))
        assertEquals("Proceeded with removing candidate 4 in R1C3", game.checkpoints.last().description)
        assertEquals(Sudoku.bit(4), game.crossedOffNotes()[2])
        assertTrue(game.restoreCheckpoint(1))
        assertEquals("Proceeded with adding candidate 4 in R1C3", game.checkpoints.single().description)
        assertEquals(Sudoku.bit(4), game.notes[2])
        assertEquals(0, game.crossedOffNotes()[2])
        assertTrue(game.redo())
        assertEquals(Sudoku.bit(4), game.crossedOffNotes()[2])
        assertTrue(game.restoreCheckpoint(0))
        assertTrue(game.redo())
        assertEquals(Sudoku.bit(4), game.notes[2])
        assertTrue(game.redo())
        assertEquals(0, game.notes[2])
    }

    @Test fun autoNotesNoOpKeepsForwardHistoryAndTheEarlierCheckpointDescription() {
        val game = game()
        assertTrue(game.autoNotes())
        assertTrue(game.createCheckpoint())
        assertTrue(game.createCheckpoint())
        assertTrue(game.enter(4))
        assertTrue(game.restoreCheckpoint(1))
        assertFalse(game.autoNotes())
        assertTrue(game.canRedo)
        assertEquals("Proceeded with entering 4 in R1C3", game.checkpoints.single().description)
    }

    @Test fun restoresAndReplaysEveryLaterTransactionAcrossNestedCheckpoints() {
        val game = game()
        game.notesMode = true
        game.select(3)
        assertTrue(game.enter(4))
        game.select(2)
        assertTrue(game.enter(4))
        game.notesMode = false
        assertTrue(game.createCheckpoint())

        assertTrue(game.enter(4))
        assertEquals(0, game.notes[3])
        assertEquals("Proceeded with entering 4 in R1C3", game.checkpoints.single().description)
        assertTrue(game.createCheckpoint())
        assertTrue(game.enter(2))
        assertEquals("Proceeded with replacing 4 with 2 in R1C3", game.checkpoints.last().description)
        assertTrue(game.createCheckpoint())
        assertTrue(game.erase())
        assertEquals("Proceeded with erasing R1C3", game.checkpoints.last().description)
        assertTrue(game.createCheckpoint())
        assertTrue(game.autoNotes())
        assertEquals("Proceeded with auto-filling candidates", game.checkpoints.last().description)
        val autoNotes = game.notes.copyOf()
        assertTrue(game.undo())

        val saved = reopen(game)
        assertTrue(saved.restoreCheckpoint(0))
        assertTrue(saved.checkpoints.isEmpty())
        assertEquals(2, saved.selected)
        assertEquals(0, saved.values[2])
        assertEquals(Sudoku.bit(4), saved.notes[2])
        assertEquals(Sudoku.bit(4), saved.notes[3])
        val foursAtCheckpoint = saved.remaining(4)
        assertTrue(saved.canUndo)
        assertTrue(saved.redo())
        assertEquals(4, saved.values[2])
        assertEquals(0, saved.notes[2])
        assertEquals(0, saved.notes[3])
        assertEquals(foursAtCheckpoint - 1, saved.remaining(4))
        assertTrue(saved.redo())
        assertEquals(2, saved.values[2])
        assertEquals(Sudoku.bit(4), saved.notes[3])
        assertTrue(saved.redo())
        assertEquals(0, saved.values[2])
        assertEquals(Sudoku.bit(4), saved.notes[2])
        assertTrue(saved.redo())
        assertArrayEquals(autoNotes, saved.notes)
        assertFalse(saved.canRedo)
        assertTrue(saved.checkpoints.isEmpty())
    }

    @Test fun restoringAMiddleCheckpointConsumesItAndItsSuccessorsAcrossSaves() {
        val game = game()
        assertTrue(game.createCheckpoint())
        assertTrue(game.createCheckpoint())
        assertTrue(game.enter(4))
        assertTrue(game.createCheckpoint())
        assertTrue(game.enter(2))

        val saved = reopen(game)
        val earlier = saved.checkpoints[0]
        assertEquals(earlier.position, saved.checkpoints[1].position)
        assertTrue(saved.restoreCheckpoint(1))
        assertEquals(0, saved.values[2])
        assertEquals(listOf(earlier), saved.checkpoints)
        assertFalse(saved.restoreCheckpoint(1))

        val reopened = reopen(saved)
        assertEquals(listOf(earlier), reopened.checkpoints)
        assertTrue(reopened.redo())
        assertEquals(4, reopened.values[2])
        assertTrue(reopened.redo())
        assertEquals(2, reopened.values[2])
        assertFalse(reopened.canRedo)
        assertEquals(listOf(earlier), reopened.checkpoints)
        assertTrue(reopened.restoreCheckpoint(0))
        assertTrue(reopened.checkpoints.isEmpty())
        assertFalse(reopened.restoreCheckpoint(0))
        assertTrue(reopened.canRedo)
    }

    @Test fun nonMonotonicCheckpointPositionsRemainRestorableUntilTheirBranchIsDiscarded() {
        val game = game()
        assertTrue(game.enter(4))
        assertTrue(game.createCheckpoint())
        assertTrue(game.enter(2))
        assertTrue(game.undo())
        assertTrue(game.undo())
        assertTrue(game.canRedo)
        assertTrue(game.createCheckpoint())
        assertTrue(game.canRedo)

        val saved = reopen(game)
        assertTrue(saved.redo())
        assertTrue(saved.redo())
        assertEquals(2, saved.values[2])
        val earlier = saved.checkpoints.first()
        assertTrue(saved.restoreCheckpoint(1))
        assertEquals(0, saved.values[2])
        assertEquals(listOf(earlier), saved.checkpoints)
        assertTrue(saved.canRedo)
        assertTrue(saved.createCheckpoint())
        assertTrue(saved.enter(1))
        assertFalse(saved.canRedo)
        assertEquals(1, saved.checkpoints.size)
        assertEquals("Proceeded with entering 1 in R1C3", saved.checkpoints.single().description)
        assertTrue(saved.createCheckpoint())
        assertTrue(saved.restoreCheckpoint(0))
        assertEquals(0, saved.values[2])
        assertTrue(saved.redo())
        assertEquals(1, saved.values[2])
        assertTrue(saved.checkpoints.isEmpty())

        assertTrue(game.restoreCheckpoint(0))
        assertEquals(4, game.values[2])
        assertTrue(game.checkpoints.isEmpty())
        assertTrue(game.canUndo)
        assertTrue(game.redo())
        assertEquals(2, game.values[2])
    }

    @Test fun redoingAMoveFromALegacySaveRecordsAFallbackDescription() {
        val game = game()
        assertTrue(game.enter(4))
        assertTrue(game.undo())
        val legacy = JSONObject(SaveFormat.encode(game, 0))
        legacy.getJSONObject("history").getJSONArray("redo").getJSONObject(0).remove("action")

        val saved = checkNotNull(SaveFormat.game(legacy.toString()))
        assertTrue(saved.checkpoints.isEmpty())
        assertTrue(saved.createCheckpoint())
        assertTrue(saved.redo())
        assertEquals(4, saved.values[2])
        assertEquals("Proceeded with redoing a saved move", saved.checkpoints.single().description)

        val reopened = reopen(saved)
        assertEquals("Proceeded with redoing a saved move", reopened.checkpoints.single().description)
        assertTrue(reopened.restoreCheckpoint(0))
        val restored = reopen(reopened)
        assertTrue(restored.checkpoints.isEmpty())
        assertEquals(0, restored.values[2])
        assertTrue(restored.redo())
        assertEquals(4, restored.values[2])
        assertFalse(restored.canRedo)
    }

    @Test fun restoresSelectionHighlightsAndMistakesWithoutRewindingClock() {
        val game = game()
        game.start(1_000)
        game.select(40)
        assertTrue(game.enter(3))
        assertTrue(game.conflicts[40])
        game.changeEntryOrder(EntryOrder.DIGIT_FIRST)
        assertFalse(game.tapDigit(7))
        game.select(2)
        game.notesMode = true
        assertTrue(game.enter(4))
        game.markMistakes()
        assertTrue(game.createCheckpoint())

        game.notesMode = false
        game.select(40)
        assertTrue(game.enter(5))
        assertFalse(game.conflicts[40])
        assertFalse(game.tapDigit(8))
        val saved = reopen(game, 5_000)
        saved.start(6_000)
        assertTrue(saved.restoreCheckpoint(0))
        assertTrue(saved.checkpoints.isEmpty())
        assertEquals(2, saved.selected)
        assertTrue(saved.notesMode)
        assertEquals(7, saved.pickedDigit)
        assertEquals(4, saved.highlightedDigit)
        assertEquals(Sudoku.bit(4), saved.notes[2])
        assertTrue(saved.conflicts[40])
        assertEquals(setOf(40), saved.markedErrors)
        assertEquals(5_000L, saved.elapsed(7_000))
        val afterRestore = reopen(saved, 7_000)
        assertEquals(7, afterRestore.pickedDigit)
        assertEquals(4, afterRestore.highlightedDigit)
        assertEquals(setOf(40), afterRestore.markedErrors)
    }

    @Test fun redoCanCompletePuzzleWithAnActiveCheckpointAndRestartClearsCheckpoints() {
        val game = game()
        val emptyCells = game.values.indices.filter { game.values[it] == 0 }
        for (cell in emptyCells.dropLast(1)) {
            game.select(cell)
            assertTrue(game.enter(game.puzzle.solution[cell]))
        }
        val last = emptyCells.last()
        game.select(last)
        assertTrue(game.createCheckpoint())
        assertTrue(game.createCheckpoint())
        assertTrue(game.enter(game.puzzle.solution[last]))
        assertTrue(game.restoreCheckpoint(1))
        assertTrue(game.hasBlank)
        assertTrue(game.redo())
        assertArrayEquals(game.puzzle.solution, game.values)
        assertEquals(1, game.checkpoints.size)
        assertTrue(game.finish(7_000))
        assertTrue(game.checkpoints.isEmpty())
        assertFalse(game.createCheckpoint())
        assertNull(SaveFormat.game(SaveFormat.encode(game, 7_000)))
        game.reset(10_000)
        assertTrue(game.createCheckpoint())
        game.reset(20_000)
        assertTrue(game.checkpoints.isEmpty())
        assertTrue(game.createCheckpoint())
        assertFalse(game.finish(27_000))
    }

    @Test fun malformedCheckpointOrHistoryDoesNotDiscardAUsableBoard() {
        val game = game()
        assertTrue(game.enter(4))
        assertTrue(game.createCheckpoint())
        assertTrue(game.enter(2))
        assertTrue(game.undo())
        val malformedCheckpoint = JSONObject(SaveFormat.encode(game, 0))
        malformedCheckpoint.getJSONArray("checkpoints").getJSONObject(0).put("position", 100)
        val saved = checkNotNull(SaveFormat.game(malformedCheckpoint.toString()))
        assertEquals(4, saved.values[2])
        assertTrue(saved.checkpoints.isEmpty())
        assertTrue(saved.canUndo)
        assertTrue(saved.canRedo)

        val malformedHistory = JSONObject(SaveFormat.encode(game, 0))
        malformedHistory.getJSONObject("history").getJSONArray("undo").put(JSONObject())
        val recovered = checkNotNull(SaveFormat.game(malformedHistory.toString()))
        assertEquals(4, recovered.values[2])
        assertTrue(recovered.checkpoints.isEmpty())
        assertFalse(recovered.canUndo)
        assertTrue(recovered.redo())
        assertEquals(2, recovered.values[2])
    }
}
