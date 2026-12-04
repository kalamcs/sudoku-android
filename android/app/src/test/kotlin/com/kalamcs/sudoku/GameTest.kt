// Copyright (c) 2026 Kalam Shah
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.kalamcs.sudoku

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    private fun game(): Game {
        val givens = checkNotNull(Sudoku.decode(Guide.NAKED_BOARD))
        return Game(Puzzle(Difficulty.EASY, givens, checkNotNull(Sudoku.solve(givens))))
    }

    @Test fun continueHidesOnlyAnUntouchedPuzzlePlayedForAtMostTenSeconds() {
        val untouched = game()
        untouched.start(50)
        assertFalse(untouched.canContinue(10_050))
        assertTrue(untouched.canContinue(10_051))

        val edited = game()
        edited.notesMode = true
        assertTrue(edited.enter(4))
        assertTrue(edited.canContinue(0))
        assertTrue(edited.undo())
        assertTrue(edited.canContinue(0))
        edited.finish(0)
        assertFalse(edited.canContinue(12_000))
    }

    @Test fun remainingPlacementsTrackBoardEntriesAndUndo() {
        val game = game()
        val starting = game.remaining(5)
        game.select(40)
        game.notesMode = true
        assertTrue(game.enter(5))
        assertEquals(starting, game.remaining(5))
        game.notesMode = false
        assertTrue(game.enter(5))
        assertEquals(starting - 1, game.remaining(5))
        assertTrue(game.undo())
        assertEquals(starting, game.remaining(5))
    }

    @Test fun cellFirstCanClearACompletedDigitWithoutAllowingAnExtraPlacement() {
        val game = game()
        val cells = game.values.indices.filter { game.values[it] == 0 && game.puzzle.solution[it] == 1 }
        for (cell in cells) {
            game.select(cell)
            assertTrue(game.tapDigit(1))
        }
        assertEquals(0, game.remaining(1))

        game.select(game.values.indexOf(0))
        assertFalse(game.canTapDigit(1))
        game.select(cells.last())
        game.notesMode = true
        assertFalse(game.canTapDigit(1))
        game.notesMode = false
        assertTrue(game.canTapDigit(1))
        assertTrue(game.tapDigit(1))
        assertEquals(0, game.values[cells.last()])
        assertEquals(1, game.remaining(1))
    }

    @Test fun completedDigitsCanBeRemovedButNotAddedAsNotesInEitherEntryOrder() {
        val notedCell = 10
        val finalOne = 78
        val one = Sudoku.bit(1)
        val seven = Sudoku.bit(7)
        for (order in EntryOrder.entries) {
            val game = game()
            for (cell in game.values.indices.filter { it != finalOne && game.values[it] == 0 && game.puzzle.solution[it] == 1 }) {
                game.select(cell)
                assertTrue(game.enter(1))
            }
            assertEquals(1, game.remaining(1))
            game.select(notedCell)
            game.notesMode = true
            assertTrue(game.enter(1))
            assertTrue(game.enter(7))
            game.select(finalOne)
            game.notesMode = false
            assertTrue(game.enter(1))
            assertEquals(0, game.remaining(1))
            assertEquals(one or seven, game.notes[notedCell])

            game.changeEntryOrder(order)
            game.notesMode = true
            if (order == EntryOrder.CELL_FIRST) {
                game.select(notedCell)
                assertTrue(game.canTapDigit(1))
                assertTrue(game.tapDigit(1))
                assertFalse(game.canTapDigit(1))
                assertFalse(game.tapDigit(1))
            } else {
                assertTrue(game.canTapDigit(1))
                assertFalse(game.tapDigit(1))
                assertEquals(1, game.pickedDigit)
                assertFalse(game.tapCell(2))
                assertEquals(0, game.notes[2])
                assertTrue(game.tapCell(notedCell))
                assertFalse(game.tapCell(notedCell))
            }
            assertEquals(seven, game.notes[notedCell])
        }
    }

    @Test fun changingEntryOrderAfterAWinCarriesIntoReplay() {
        val game = game()
        game.finish(0)
        assertTrue(game.changeEntryOrder(EntryOrder.DIGIT_FIRST))
        game.reset(0)
        assertEquals(EntryOrder.DIGIT_FIRST, game.entryOrder)
        assertFalse(game.tapDigit(4))
        assertEquals(4, game.pickedDigit)
    }

    @Test fun notesConflictsAndUndoRedoStayInSync() {
        val game = game()
        game.select(40)
        assertTrue(game.autoNotes())
        assertEquals(Sudoku.bit(5), game.notes[40])
        assertTrue(game.enter(5))
        assertEquals(5, game.values[40])
        assertEquals(0, game.notes[40])
        assertTrue(Sudoku.peers[40].all { game.notes[it] and Sudoku.bit(5) == 0 })
        assertTrue(game.undo())
        assertEquals(0, game.values[40])
        assertEquals(Sudoku.bit(5), game.notes[40])
        assertTrue(game.redo())
        assertTrue(game.enter(3))
        assertEquals(listOf(40), game.mistakes())
        assertTrue(game.conflicts[40])
        game.markMistakes()
        assertEquals(setOf(40), game.markedErrors)
        assertTrue(game.erase())
        assertFalse(game.conflicts[40])
        assertTrue(game.markedErrors.isEmpty())
        assertFalse(game.canRedo)
    }

    @Test fun givenCellsCanHighlightDigitsWithoutEditingOrAddingHistory() {
        val game = game()
        game.select(0)
        assertFalse(game.enter(5))
        assertEquals(5, game.highlightedDigit)
        assertEquals(5, game.values[0])
        assertFalse(game.canUndo)
        game.select(2)
        assertEquals(0, game.highlightedDigit)
    }

    @Test fun digitFirstSelectionAppliesToMultipleCellsAndPreservesUndoHistory() {
        val game = game()
        assertTrue(game.changeEntryOrder(EntryOrder.DIGIT_FIRST))
        assertFalse(game.tapDigit(4))
        assertEquals(4, game.matchingDigit)
        assertEquals(0, game.values[2])
        assertFalse(game.canUndo)

        assertFalse(game.tapCell(0))
        assertEquals(5, game.values[0])
        assertEquals(4, game.pickedDigit)
        assertTrue(game.tapCell(2))
        assertFalse(game.tapCell(2))
        assertEquals(4, game.values[2])
        assertTrue(game.tapCell(40))
        assertEquals(4, game.values[40])
        assertTrue(game.undo())
        assertEquals(0, game.values[40])
        assertEquals(4, game.values[2])
        assertTrue(game.redo())
        assertEquals(4, game.values[40])
        assertEquals(4, game.matchingDigit)
        assertFalse(game.tapDigit(4))
        assertEquals(0, game.pickedDigit)
    }

    @Test fun digitFirstNotesAndSelectionResumeFromTheSavedPuzzle() {
        val game = game()
        game.changeEntryOrder(EntryOrder.DIGIT_FIRST)
        game.notesMode = true
        assertFalse(game.tapDigit(4))
        assertTrue(game.tapCell(2))
        assertEquals(Sudoku.bit(4), game.notes[2])
        assertEquals(4, game.matchingNote(2))
        assertTrue(game.tapCell(40))

        val restored = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 0)))
        assertEquals(EntryOrder.DIGIT_FIRST, restored.entryOrder)
        assertEquals(4, restored.pickedDigit)
        assertTrue(restored.notesMode)
        assertTrue(restored.tapCell(2))
        assertEquals(0, restored.notes[2])
        assertEquals(Sudoku.bit(4), restored.notes[40])
        assertTrue(restored.changeEntryOrder(EntryOrder.CELL_FIRST))
        assertEquals(0, restored.pickedDigit)
        assertTrue(restored.tapDigit(5))
        assertEquals(Sudoku.bit(5), restored.notes[2])
    }

    @Test fun correctingTheLatestEntryRestoresOnlyTheNotesItRemoved() {
        val game = game()
        val four = Sudoku.bit(4)
        val two = Sudoku.bit(2)
        val eight = Sudoku.bit(8)
        game.notes[3] = four or two or eight
        game.notes[5] = eight
        game.notes[40] = four

        game.select(2)
        assertTrue(game.enter(4))
        assertEquals(two or eight, game.notes[3])
        game.select(40)
        game.select(2)
        assertTrue(game.enter(2))
        assertEquals(four or eight, game.notes[3])
        assertEquals(eight, game.notes[5])
        assertEquals(four, game.notes[40])
        assertTrue(game.erase())
        assertEquals(four or two or eight, game.notes[3])
    }

    @Test fun erasingTheLatestEntryRestoresItsOwnNotesThroughSaveAndUndoRedo() {
        val game = game()
        val cell = 40
        val originalNotes = Sudoku.bit(5) or Sudoku.bit(9)
        game.select(cell)
        game.notesMode = true
        assertTrue(game.enter(5))
        assertTrue(game.enter(9))
        game.notesMode = false
        assertTrue(game.enter(5))
        assertEquals(0, game.notes[cell])

        val restored = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 0)))
        assertEquals(PrunedNotes(cell, emptyList(), originalNotes), restored.prunedNotes)
        assertTrue(restored.undo())
        assertEquals(0, restored.values[cell])
        assertEquals(originalNotes, restored.notes[cell])
        assertTrue(restored.redo())
        assertEquals(5, restored.values[cell])
        assertEquals(0, restored.notes[cell])

        assertTrue(restored.enter(2))
        assertEquals(0, restored.notes[cell])
        assertTrue(restored.erase())
        assertEquals(0, restored.values[cell])
        assertEquals(originalNotes, restored.notes[cell])
    }

    @Test fun tappingTheSameDigitTwiceInCellFirstRestoresTheOriginalNotes() {
        val game = game()
        val cell = 40
        game.select(cell)
        assertTrue(game.autoNotes())
        val originalNotes = game.notes[cell]
        assertEquals(Sudoku.bit(5), originalNotes)

        assertTrue(game.tapDigit(5))
        assertEquals(5, game.values[cell])
        assertEquals(0, game.notes[cell])
        assertTrue(game.tapDigit(5))
        assertEquals(0, game.values[cell])
        assertEquals(originalNotes, game.notes[cell])
    }

    @Test fun olderPeerOnlyPruningStillRestoresThePeerNote() {
        val game = game()
        game.notes[3] = Sudoku.bit(4)
        game.select(2)
        assertTrue(game.enter(4))
        val saved = JSONObject(SaveFormat.encode(game, 0)).put(
            "prunedNotes", JSONObject().put("cell", 2).put("peers", JSONArray(listOf(3))),
        )
        val restored = checkNotNull(SaveFormat.game(saved.toString()))
        assertTrue(restored.erase())
        assertEquals(0, restored.notes[2])
        assertEquals(Sudoku.bit(4), restored.notes[3])
    }

    @Test fun editingAnotherCellInvalidatesNoteRestoration() {
        val game = game()
        game.notes[3] = Sudoku.bit(4)
        game.select(2)
        assertTrue(game.enter(4))

        game.select(40)
        game.notesMode = true
        assertTrue(game.enter(5))
        game.notesMode = false
        game.select(2)
        assertTrue(game.enter(2))
        assertEquals(0, game.notes[3])
        assertEquals(Sudoku.bit(5), game.notes[40])
    }

    @Test fun undoRedoAndSavedGamesPreserveEligibleNoteRestoration() {
        val game = game()
        val four = Sudoku.bit(4)
        game.notes[3] = four
        game.select(2)
        assertTrue(game.enter(4))
        assertTrue(game.undo())
        assertEquals(four, game.notes[3])
        assertTrue(game.redo())
        assertEquals(0, game.notes[3])

        val restored = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 0)))
        assertTrue(restored.enter(2))
        assertEquals(four, restored.notes[3])
    }

    @Test fun savedUndoAndRedoRestoreEntriesNotesAndPruningInOrder() {
        val game = game()
        game.select(3)
        game.notesMode = true
        assertTrue(game.enter(4))
        game.notesMode = false
        game.select(2)
        assertTrue(game.enter(4))
        assertTrue(game.enter(2))
        assertTrue(game.undo())

        val restored = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 0)))
        assertEquals(4, restored.values[2])
        assertEquals(0, restored.notes[3])
        assertEquals(PrunedNotes(2, listOf(3)), restored.prunedNotes)
        assertTrue(restored.undo())
        assertEquals(0, restored.values[2])
        assertEquals(Sudoku.bit(4), restored.notes[3])
        assertTrue(restored.undo())
        assertEquals(0, restored.notes[3])
        assertFalse(restored.canUndo)

        val reopened = checkNotNull(SaveFormat.game(SaveFormat.encode(restored, 0)))
        assertTrue(reopened.redo())
        assertEquals(Sudoku.bit(4), reopened.notes[3])
        assertTrue(reopened.redo())
        assertEquals(4, reopened.values[2])
        assertEquals(0, reopened.notes[3])
        assertTrue(reopened.redo())
        assertEquals(2, reopened.values[2])
        assertEquals(Sudoku.bit(4), reopened.notes[3])
        assertFalse(reopened.canRedo)
    }

    @Test fun damagedHistoryDoesNotPreventResumingTheCurrentBoard() {
        val game = game()
        game.select(2)
        assertTrue(game.enter(4))
        assertTrue(game.enter(2))
        assertTrue(game.undo())
        val saved = JSONObject(SaveFormat.encode(game, 0))
        saved.getJSONObject("history").getJSONArray("undo").put(JSONObject())

        val restored = checkNotNull(SaveFormat.game(saved.toString()))
        assertEquals(4, restored.values[2])
        assertFalse(restored.canUndo)
        assertTrue(restored.redo())
        assertEquals(2, restored.values[2])
    }

    @Test fun explicitCandidateRemovalsSurviveSavedHistoryAndFollowUndoAndRedo() {
        val game = game()
        val digit = Sudoku.bit(5)
        game.select(40)
        game.notesMode = true
        assertTrue(game.enter(5))
        assertTrue(game.enter(5))
        assertEquals(0, game.notes[40])
        game.notesMode = false
        game.select(2)
        assertTrue(game.enter(4))

        val restored = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 0)))
        assertEquals(digit, restored.crossedOffNotes()[40])
        assertTrue(restored.undo())
        assertTrue(restored.undo())
        assertEquals(0, restored.crossedOffNotes()[40])
        assertTrue(restored.redo())
        assertEquals(digit, restored.crossedOffNotes()[40])
        restored.select(40)
        restored.notesMode = true
        assertTrue(restored.enter(5))
        assertEquals(0, restored.crossedOffNotes()[40])
    }

    @Test fun autoNotesCleanupDoesNotCrossOffACandidateThatLaterBecomesLegal() {
        val game = game()
        val digit = Sudoku.bit(4)
        game.select(2)
        assertTrue(game.enter(4))
        game.select(5)
        game.notesMode = true
        assertTrue(game.enter(4))
        assertTrue(game.autoNotes())
        assertEquals(0, game.notes[5] and digit)
        assertEquals(0, game.crossedOffNotes()[5] and digit)
        game.select(2)
        assertTrue(game.erase())
        assertEquals(digit, Sudoku.candidates(game.values, 5) and digit)

        val restored = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 0)))
        assertEquals(0, restored.crossedOffNotes()[5] and digit)
        assertTrue(restored.undo())
        assertTrue(restored.undo())
        assertEquals(digit, restored.notes[5] and digit)
        assertTrue(restored.redo())
        assertEquals(0, restored.notes[5] and digit)
        assertTrue(restored.redo())
        assertEquals(digit, Sudoku.candidates(restored.values, 5) and digit)
        assertEquals(0, restored.crossedOffNotes()[5] and digit)
    }

    @Test fun selectedDigitsHighlightOnlyMatchingPencilMarks() {
        val game = game()
        game.notes[40] = Sudoku.bit(5) or Sudoku.bit(9)
        game.notes[2] = Sudoku.bit(9)

        game.select(0)
        assertEquals(5, game.matchingNote(40))
        assertEquals(0, game.matchingNote(2))
        assertFalse(game.enter(9))
        assertEquals(9, game.matchingNote(40))
        assertEquals(9, game.matchingNote(2))
        assertFalse(game.canUndo)

        game.select(40)
        assertEquals(0, game.matchingNote(2))
        game.notesMode = true
        assertTrue(game.enter(9))
        assertEquals(0, game.matchingNote(40))
        assertEquals(9, game.matchingNote(2))
        assertEquals(Sudoku.bit(5), game.notes[40])
        assertTrue(game.undo())
        assertEquals(9, game.matchingNote(40))
        game.notesMode = false
        assertTrue(game.enter(5))
        assertEquals(5, game.matchingDigit)
        assertEquals(0, game.matchingNote(2))
    }

    @Test fun pencilMarkConflictsFollowTheCurrentRowColumnAndBox() {
        val game = game()
        val cell = 3
        game.select(cell)
        game.notesMode = true
        for (digit in listOf(3, 4, 6, 9)) assertTrue(game.enter(digit))
        val conflicts = Sudoku.bit(3) or Sudoku.bit(4) or Sudoku.bit(9)
        assertEquals(conflicts, game.conflictingNotes(cell))
        assertTrue(game.undo())
        assertEquals(conflicts and Sudoku.bit(9).inv(), game.conflictingNotes(cell))
        assertTrue(game.redo())
        val restored = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 0)))
        assertEquals(conflicts, restored.conflictingNotes(cell))
        assertTrue(restored.notes[cell] and Sudoku.bit(6) != 0)
    }

    @Test fun pausedGameDoesNotAccumulateTime() {
        val game = game()
        game.start(1_000)
        game.stop(3_345)
        game.paused = true
        game.start(30_000)
        assertEquals(2_345L, game.elapsed(45_000))
        assertFalse(game.enter(3))
        game.paused = false
        game.start(50_000)
        assertEquals(3_960L, game.elapsed(51_615))
    }

    @Test fun completingAReplayDoesNotRecordAnotherWinEvenAfterRestoringIt() {
        val game = game()
        assertTrue(game.finish(0))
        game.reset(1_000)
        assertFalse(game.finished)

        val restored = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 2_000)))
        assertFalse(restored.finish(3_000))
        assertTrue(restored.finished)
    }

    @Test fun replacingThePuzzleOnlyProtectsEntriesAndNotes() {
        val game = game()
        game.start(1_000)
        game.stop(2_000)
        game.select(2)
        assertFalse(game.hasProgress)
        assertTrue(game.enter(4))
        assertTrue(game.hasProgress)
        assertTrue(game.erase())
        assertFalse(game.hasProgress)
        game.notesMode = true
        assertTrue(game.enter(4))
        assertTrue(game.hasProgress)
    }

    @Test fun oldSaveRestoresEntriesNotesAndTimeAndCanRoundTripNatively() {
        val game = game()
        val legacy = JSONObject()
            .put("v", 1)
            .put("d", "easy")
            .put("p", Guide.NAKED_BOARD)
            .put("s", game.puzzle.solution.joinToString(""))
            .put("b", Guide.NAKED_BOARD.replaceRange(2, 3, "4"))
            .put("n", List(81) { if (it == 40) "59" else "" }.joinToString("."))
            .put("e", 95)
            .put("z", 1)
            .put("w", 0)
        val restored = checkNotNull(SaveFormat.game(legacy.toString()))
        assertEquals(4, restored.values[2])
        assertEquals(listOf(5, 9), Sudoku.digitsIn(restored.notes[40]))
        assertEquals(EntryOrder.CELL_FIRST, restored.entryOrder)
        assertEquals(0, restored.pickedDigit)
        assertTrue(restored.editHistory().undo.isEmpty())
        assertTrue(restored.editHistory().redo.isEmpty())
        assertTrue(restored.checkpoints.isEmpty())
        assertEquals(95_000L, restored.elapsed(1234))
        assertTrue(restored.paused)
        restored.select(40)
        restored.notesMode = true
        val native = checkNotNull(SaveFormat.game(SaveFormat.encode(restored, 1432)))
        assertEquals(40, native.selected)
        assertTrue(native.notesMode)
        assertEquals(95_000L, native.elapsedMs)
        assertNull(SaveFormat.game(legacy.put("n", "garbage").toString()))
    }

    @Test fun oldStatsKeepWinsBestTimeAndAverage() {
        val legacy = """{"hard":{"best":258,"bestAt":1700000000000,"wins":3,"totalTime":994,"timedWins":3}}"""
        val restored = SaveFormat.records(legacy)
        val hard = restored.getValue(Difficulty.HARD)
        assertEquals(3L, hard.wins)
        assertEquals(258L, hard.best)
        assertEquals(331L, hard.average)
        assertTrue(hard.win(250, 1700000010000))
        val native = SaveFormat.records(SaveFormat.encode(restored)).getValue(Difficulty.HARD)
        assertEquals(4L, native.wins)
        assertEquals(250L, native.best)
        assertEquals(311L, native.average)
    }
}
