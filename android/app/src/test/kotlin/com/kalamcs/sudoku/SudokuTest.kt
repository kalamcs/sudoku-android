// Copyright (c) 2026 Kalam Shah
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.kalamcs.sudoku

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SudokuTest {
    private fun board(text: String) = checkNotNull(Sudoku.decode(text))
    private val assets = mutableMapOf<Difficulty, ByteArray>()

    private fun catalog(difficulty: Difficulty) = assets.getOrPut(difficulty) {
        checkNotNull(javaClass.getResourceAsStream("/puzzles/${difficulty.key}.sudoku")).use { it.readBytes() }
    }

    private fun puzzle(difficulty: Difficulty, random: Random): Puzzle {
        if (difficulty == Difficulty.EASY) return Sudoku.generateEasy(random)
        val data = catalog(difficulty)
        return RatedPuzzleBank.select(difficulty, data.size.toLong(), random) { offset, record ->
            data.copyInto(record, startIndex = offset.toInt(), endIndex = offset.toInt() + record.size)
        }
    }

    private fun IntArray.crossOff(removals: List<CandidateRemoval>) {
        for ((cell, digit) in removals) this[cell] = this[cell] or Sudoku.bit(digit)
    }

    @Test fun generatedPuzzlesAreUniqueAndMatchDifficulty() {
        val random = Random(0x1a2b3c4d)
        for (difficulty in Difficulty.entries) repeat(24) {
            val puzzle = puzzle(difficulty, random)
            assertEquals(difficulty, puzzle.difficulty)
            assertEquals(1, Sudoku.countSolutions(puzzle.givens))
            assertArrayEquals(puzzle.solution, Sudoku.solve(puzzle.givens))
            if (difficulty == Difficulty.EASY) assertTrue(Sudoku.solvesWithSingles(puzzle.givens))
        }
    }

    @Test fun seDifficultyBandsHaveNoGapsOrOverlaps() {
        assertTrue(25 in Difficulty.EASY.seRatings)
        assertTrue(26 in Difficulty.MEDIUM.seRatings)
        assertTrue(44 in Difficulty.MEDIUM.seRatings)
        assertTrue(45 in Difficulty.HARD.seRatings)
        assertTrue(85 in Difficulty.HARD.seRatings)
        assertTrue(86 in Difficulty.EXTREME.seRatings)
        for (rating in 10 until 200) {
            assertEquals(1, Difficulty.entries.count { rating in it.seRatings })
        }
    }

    @Test fun everyBundledTemplateAndVariationHasOneSolutionAndFitsItsBand() {
        val sources = checkNotNull(javaClass.getResourceAsStream("/puzzles/se-templates.tsv"))
            .bufferedReader().useLines { lines ->
                lines.filterNot { it.startsWith("#") }.map { it.split('\t') }.groupBy { it[0] }
            }
        val distinctBoards = mutableSetOf<String>()
        for (difficulty in listOf(Difficulty.MEDIUM, Difficulty.HARD, Difficulty.EXTREME)) {
            val data = catalog(difficulty)
            val source = sources.getValue(difficulty.key)
            val templates = source.chunked(RatedPuzzleBank.VARIANT_COUNT + 1)
            assertEquals(templates.size * RatedPuzzleBank.RECORD_SIZE, data.size)
            assertTrue(templates.size >= 300)
            for ((index, template) in templates.withIndex()) {
                assertEquals(RatedPuzzleBank.VARIANT_COUNT + 1, template.size)
                val offset = index * RatedPuzzleBank.RECORD_SIZE
                val record = data.copyOfRange(offset, offset + RatedPuzzleBank.RECORD_SIZE)
                for ((variant, row) in template.withIndex()) {
                    val (_, id, rating, givens, solution) = row
                    val puzzle = RatedPuzzleBank.decode(difficulty, record, variant)
                    assertEquals(template.first()[1], id)
                    assertEquals(rating.toInt(), RatedPuzzleBank.rating(record, variant))
                    assertArrayEquals(board(givens), puzzle.givens)
                    assertArrayEquals(board(solution), puzzle.solution)
                    assertTrue("Duplicate board $givens", distinctBoards.add(givens))
                    assertEquals("Board $givens", 1, Sudoku.countSolutions(puzzle.givens, 2))
                    assertArrayEquals(puzzle.solution, Sudoku.solve(puzzle.givens))
                }
            }
        }
    }

    @Test fun loadingAVariantReadsJustOneAlignedRecord() {
        val difficulty = Difficulty.MEDIUM
        val data = catalog(difficulty)
        var reads = 0
        val record = ByteArray(RatedPuzzleBank.RECORD_SIZE)
        val puzzle = RatedPuzzleBank.select(difficulty, data.size.toLong(), Random(81)) { position, bytes ->
            reads++
            assertEquals(RatedPuzzleBank.RECORD_SIZE, bytes.size)
            assertEquals(0L, position % bytes.size)
            data.copyInto(bytes, startIndex = position.toInt(), endIndex = position.toInt() + bytes.size)
            bytes.copyInto(record)
        }
        assertEquals(1, reads)
        assertEquals(difficulty, puzzle.difficulty)
        assertTrue((1..RatedPuzzleBank.VARIANT_COUNT).any {
            RatedPuzzleBank.decode(difficulty, record, it).givens.contentEquals(puzzle.givens)
        })
        assertFalse(RatedPuzzleBank.decode(difficulty, record, 0).givens.contentEquals(puzzle.givens))
    }

    @Test fun contradictoryGivensAreRejected() {
        val board = IntArray(81).apply { this[0] = 1; this[1] = 1 }
        assertNull(Sudoku.solve(board))
        assertNull(Sudoku.hint(board))
        assertEquals(0, Sudoku.countSolutions(board))
        assertEquals(2, Sudoku.countSolutions(IntArray(81), 2))
        assertNull(Sudoku.uniqueSolution(IntArray(81)))
        val puzzle = board(Guide.PROOF_BOARD)
        assertArrayEquals(Sudoku.solve(puzzle), Sudoku.uniqueSolution(puzzle))
    }

    @Test fun everyHintAdvancesAValidPuzzleAndUsesACoveredTechnique() {
        val random = Random(509)
        for (difficulty in Difficulty.entries) repeat(3) {
            val puzzle = puzzle(difficulty, random)
            val work = puzzle.givens.copyOf()
            val crossedOff = IntArray(Sudoku.COUNT)
            while (0 in work) {
                val hint = checkNotNull(Sudoku.hint(work, crossedOff = crossedOff))
                assertEquals(0, work[hint.cell])
                assertTrue(hint.technique in Guide.order)
                assertTrue(hint.steps.isNotEmpty())
                assertTrue(hint.steps.all { step -> step.technique == null || step.technique in Guide.order })
                if (hint.removals.isNotEmpty()) {
                    for ((cell, digit) in hint.removals) {
                        assertEquals(0, work[cell])
                        assertTrue(puzzle.solution[cell] != digit)
                        assertEquals(0, crossedOff[cell] and Sudoku.bit(digit))
                    }
                    crossedOff.crossOff(hint.removals)
                } else {
                    assertEquals(puzzle.solution[hint.cell], hint.digit)
                    work[hint.cell] = hint.digit
                    crossedOff.fill(0)
                }
            }
            assertArrayEquals(puzzle.solution, work)
        }
    }

    @Test fun shortProofUsesTheSameTermsAsTheGuideAndNamesTheDeadEnd() {
        val board = board(Guide.PROOF_BOARD)
        val hint = checkNotNull(Sudoku.hint(board, crossedOff = IntArray(Sudoku.COUNT) { Sudoku.ALL }))
        assertEquals(1, hint.cell)
        assertEquals(5, hint.digit)
        assertEquals(Technique.CONTRADICTION, hint.technique)
        assertEquals(listOf(
            "The row, column, and box leave 3 and 5 as candidates here.",
            "Suppose 3 goes in row 1, column 2.",
            "In column 3, 3 can only go in row 4.",
            "In row 4, 7 can only go in column 9.",
            "In row 5, 7 can only go in column 1.",
            "There is nowhere to put 7 in row 7.",
            "Only 5 remains for this cell.",
        ), hint.steps.map(HintStep::text))
        assertEquals(List(3) { Technique.HIDDEN_SINGLE }, hint.steps.mapNotNull(HintStep::technique))
        val assumption = checkNotNull(hint.steps[1].proofGrid)
        assertEquals(setOf(1), assumption.assumptions)
        assertArrayEquals(board.copyOf().apply { this[1] = 3 }, assumption.values)
        assertTrue(assumption.placements.isEmpty())
        assertTrue(assumption.contradiction.isEmpty())
        val finalGrid = checkNotNull(hint.steps[5].proofGrid)
        assertEquals(setOf(1), finalGrid.assumptions)
        assertEquals(setOf(29, 35, 36), finalGrid.placements)
        assertEquals((54..62).toSet(), finalGrid.contradiction)
        assertArrayEquals(assumption.values.copyOf().apply {
            this[29] = 3
            this[35] = 7
            this[36] = 7
        }, finalGrid.values)
        assertTrue(finalGrid.contradiction.all { cell ->
            finalGrid.values[cell] != 7 && (finalGrid.values[cell] != 0 || Sudoku.candidates(finalGrid.values, cell) and Sudoku.bit(7) == 0)
        })
        val evidence = checkNotNull(hint.steps[5].details).invoke(HintBudget()).joinToString { it.text }
        assertTrue("Column 1 already contains 7" in evidence)
        assertTrue("Column 9 already contains 7" in evidence)
        assertEquals(Guide.PROOF_BOARD, board.joinToString(""))
    }

    @Test fun candidateHintsAdvanceAcrossTheSameBoardBeforeFallingBackToProof() {
        val puzzle = board(Guide.PROOF_BOARD)
        val first = checkNotNull(Sudoku.hint(puzzle))
        assertEquals(Technique.LOCKED_CANDIDATES, first.technique)
        assertEquals(listOf(CandidateRemoval(39, 2), CandidateRemoval(40, 2)), first.removals)
        val region = checkNotNull(first.region)
        assertTrue(region.cells.containsAll(first.focus.keys))
        assertTrue(region.cells.containsAll(first.removals.map(CandidateRemoval::cell)))
        val crossedOff = IntArray(Sudoku.COUNT).apply { crossOff(first.removals) }
        var handledMore = false
        repeat(Sudoku.COUNT * Sudoku.SIZE) {
            val next = checkNotNull(Sudoku.hint(puzzle, crossedOff = crossedOff))
            if (next.technique == Technique.CONTRADICTION) {
                assertTrue(handledMore)
                assertEquals(Guide.PROOF_BOARD, puzzle.joinToString(""))
                return
            }
            assertTrue(next.removals.isNotEmpty())
            assertTrue(next.removals.all { crossedOff[it.cell] and Sudoku.bit(it.digit) == 0 })
            crossedOff.crossOff(next.removals)
            handledMore = true
        }
        throw AssertionError("Did not reach the proof after all candidate eliminations")
    }

    @Test fun anEliminationHintListsOnlyCandidatesStillToCrossOff() {
        val puzzle = board(Guide.PROOF_BOARD)
        val crossedOff = IntArray(Sudoku.COUNT).apply { this[39] = Sudoku.bit(2) }
        val hint = checkNotNull(Sudoku.hint(puzzle, crossedOff = crossedOff))
        assertEquals(Technique.LOCKED_CANDIDATES, hint.technique)
        assertEquals(40, hint.cell)
        assertEquals(listOf(CandidateRemoval(40, 2)), hint.removals)
    }

    @Test fun completeNotesTurnTheReportedMultiStepPlacementIntoOneActionAtATime() {
        val puzzle = board("002051738308007006070083009900700800084130690026800000207304081040018200800070000")
        val solution = checkNotNull(Sudoku.uniqueSolution(puzzle))
        val original = checkNotNull(Sudoku.hint(puzzle))
        assertTrue(original.removals.isEmpty())
        assertTrue(original.steps.size > 1)
        var game = Game(Puzzle(Difficulty.MEDIUM, puzzle, solution))
        assertTrue(game.autoNotes())
        game.notesMode = true
        // Recreate the candidates already crossed off in the screenshot.
        val previouslyCrossedOff = listOf(
            CandidateRemoval(34, 2), CandidateRemoval(35, 3), CandidateRemoval(55, 9),
            CandidateRemoval(66, 6), CandidateRemoval(75, 6),
        )
        for ((cell, digit) in previouslyCrossedOff) {
            assertTrue(game.notes[cell] and Sudoku.bit(digit) != 0)
            game.select(cell)
            assertTrue(game.enter(digit))
        }

        repeat(Sudoku.COUNT * Sudoku.SIZE) { index ->
            val hint = checkNotNull(Sudoku.hint(game.values, crossedOff = game.crossedOffNotes(), notes = game.notes))
            assertEquals(1, hint.steps.size)
            if (index == 0) assertEquals(listOf(CandidateRemoval(73, 9)), hint.removals)
            if (hint.removals.isEmpty()) {
                assertTrue(index > 0)
                assertEquals(solution[hint.cell], hint.digit)
                return
            }
            for ((cell, digit) in hint.removals) {
                assertTrue(game.notes[cell] and Sudoku.bit(digit) != 0)
                assertTrue(solution[cell] != digit)
                game.select(cell)
                assertTrue(game.enter(digit))
            }
            if (index == 0) game = checkNotNull(SaveFormat.game(SaveFormat.encode(game, 0L)))
        }
        throw AssertionError("Did not reach the placement after following candidate hints")
    }

    @Test fun absentAndPartialNotesKeepTheDetailedHint() {
        val puzzle = board("002051738308007006070083009900700800084130690026800000207304081040018200800070000")
        val original = Sudoku.hint(puzzle)
        assertNotNull(original)
        val sparse = IntArray(Sudoku.COUNT).apply { this[0] = Sudoku.bit(4) }
        assertEquals(original, Sudoku.hint(puzzle, notes = IntArray(Sudoku.COUNT)))
        assertEquals(original, Sudoku.hint(puzzle, notes = sparse))
    }

    @Test fun theReportedNakedPairOnlySuggestsCrossingOffVisibleNotes() {
        val puzzle = board("800703000143200700057410030300000000000309007029500403000904308030105602000030050")
        val pair = Sudoku.bit(6) or Sudoku.bit(8)
        val notes = IntArray(Sudoku.COUNT).apply {
            this[4] = Sudoku.bit(5) or Sudoku.bit(9)
            for (cell in listOf(6, 7, 8, 32, 50)) this[cell] = Sudoku.bit(1)
            this[13] = this[4]
            this[14] = pair
            this[23] = pair
            for (cell in listOf(31, 40)) this[cell] = Sudoku.bit(4)
            for (cell in 33..35) this[cell] = Sudoku.bit(9)
            for (cell in listOf(54, 56)) this[cell] = Sudoku.bit(5)
            for (cell in listOf(61, 70)) this[cell] = Sudoku.bit(7)
        }
        val original = checkNotNull(Sudoku.hint(puzzle))
        assertEquals(Technique.NAKED_PAIR, original.technique)
        assertEquals(setOf(32, 50, 77), original.removals.map { it.cell }.toSet())

        val hint = checkNotNull(Sudoku.hint(puzzle, notes = notes))
        assertTrue(hint.removals.none { it in original.removals })
        assertTrue(hint.removals.all { notes[it.cell] and Sudoku.bit(it.digit) != 0 })

        notes[50] = notes[50] or Sudoku.bit(8)
        val partial = checkNotNull(Sudoku.hint(puzzle, notes = notes))
        assertEquals(listOf(CandidateRemoval(50, 8)), partial.removals)
        assertEquals(Technique.NAKED_PAIR, partial.technique)
    }

    @Test fun aBoardWithoutPencilMarksGetsAPlacementInsteadOfACrossOffHint() {
        val puzzle = board(Guide.PROOF_BOARD)
        assertTrue(checkNotNull(Sudoku.hint(puzzle)).removals.isNotEmpty())
        val hint = checkNotNull(Sudoku.hint(puzzle, notes = IntArray(Sudoku.COUNT)))
        assertTrue(hint.removals.isEmpty())
        assertEquals(checkNotNull(Sudoku.uniqueSolution(puzzle))[hint.cell], hint.digit)
    }

    @Test fun theReportedEasyPuzzleExplainsTheSingleInOneSentence() {
        val puzzle = board("068290000000700001170038609810027054702003196056904000001389007604000900900540208")
        val hint = checkNotNull(Sudoku.hint(puzzle))
        assertEquals(20, hint.cell)
        assertEquals(5, hint.digit)
        assertEquals(Technique.HIDDEN_SINGLE, hint.technique)
        assertEquals(listOf("In row 3, only column 3 can take 5."), hint.steps.map(HintStep::text))
        val notes = IntArray(Sudoku.COUNT) { if (puzzle[it] == 0) Sudoku.candidates(puzzle, it) else 0 }
        assertEquals(hint, Sudoku.hint(puzzle, notes = notes))
    }

    @Test fun hiddenSingleHighlightsTheEntireColumnThatExplainsThePlacement() {
        val puzzle = board("005806000000100000800007105790041502000000000030270400640700001002000060009000820")
        val hint = checkNotNull(Sudoku.hint(puzzle))
        assertEquals(Technique.HIDDEN_SINGLE, hint.technique)
        assertEquals(11, hint.cell)
        assertEquals(7, hint.digit)
        assertTrue(Integer.bitCount(Sudoku.candidates(puzzle, hint.cell)) > 1)
        assertEquals(HintRegion((2 until Sudoku.COUNT step Sudoku.SIZE).toSet(), "column 3"), hint.region)
        assertEquals(listOf("In column 3, only row 2 can take 7."), hint.steps.map(HintStep::text))
    }

    @Test fun expertAndHiddenPairHintsShowOnlyValidCandidatesToCrossOff() {
        val cases = listOf(
            Technique.HIDDEN_PAIR to "079000000060903107800750900008010030706000005003400000907200000680000002002160079",
            Technique.X_WING to "060050780000276003057810026400985600689000000070601894000140060106090008790060010",
            Technique.XY_WING to "168934752723518964549762381430000100005109036916203800690000003300090010050300600",
        )
        for ((technique, data) in cases) {
            val puzzle = board(data)
            val solution = checkNotNull(Sudoku.uniqueSolution(puzzle))
            val crossedOff = IntArray(Sudoku.COUNT)
            val hint = checkNotNull((0..30).asSequence().mapNotNull {
                Sudoku.hint(puzzle, crossedOff = crossedOff)?.also { hint -> crossedOff.crossOff(hint.removals) }
            }
                .takeWhile { it.removals.isNotEmpty() }.firstOrNull { it.technique == technique })
            assertTrue(hint.focus.isNotEmpty())
            for ((cell, digit) in hint.removals) {
                assertEquals(0, puzzle[cell])
                assertTrue(Sudoku.candidates(puzzle, cell) and Sudoku.bit(digit) != 0)
                assertTrue(solution[cell] != digit)
            }
            assertEquals(data, puzzle.joinToString(""))
        }
    }

    @Test fun swordfishFindsTheRemovalsInTheGuideInEitherOrientation() {
        val example = Guide.lesson(Technique.SWORDFISH).pictures.single().diagram
        fun transpose(cell: Int) = cell % Sudoku.SIZE * Sudoku.SIZE + cell / Sudoku.SIZE
        val notes = example.notes
        val rowPattern = checkNotNull(Sudoku.fish(notes, 3))
        assertEquals(Technique.SWORDFISH, rowPattern.reason.technique)
        assertEquals(Sudoku.bit(2), rowPattern.mask)
        assertEquals(example.crossed, rowPattern.cells.toSet())
        val colPattern = checkNotNull(Sudoku.fish(IntArray(Sudoku.COUNT) { notes[transpose(it)] }, 3))
        assertEquals(Sudoku.bit(2), colPattern.mask)
        assertEquals(example.crossed, colPattern.cells.map(::transpose).toSet())
    }

    @Test fun deepProofBranchesEachReachAnExplainableContradiction() {
        val board = board("079000000060903107800750900008010030706000005003400000907200000680000002002160079")
        val hint = checkNotNull(Sudoku.hint(board, crossedOff = IntArray(Sudoku.COUNT) { Sudoku.ALL }))
        assertEquals(3, hint.cell)
        assertEquals(8, hint.digit)
        var deadEnds = 0
        var nestedDeadEnds = 0
        fun checkGrid(grid: HintProofGrid, assumptions: Map<Int, Int>) {
            assertEquals(assumptions.keys, grid.assumptions)
            assumptions.forEach { (cell, digit) -> assertEquals(digit, grid.values[cell]) }
            assertEquals(board.indices.filter { board[it] == 0 && grid.values[it] != 0 && it !in assumptions }.toSet(), grid.placements)
            assertTrue(board.indices.all { board[it] == 0 || board[it] == grid.values[it] })
        }
        fun checkBranches(steps: List<HintStep>, assumptions: Map<Int, Int>) {
            val choices = steps.filter(HintStep::isProofBranch)
            if (choices.isNotEmpty()) {
                choices.forEach { choice ->
                    val grid = checkNotNull(choice.proofGrid)
                    val assumedCell = (grid.assumptions - assumptions.keys).single()
                    assertTrue(grid.values[assumedCell] in 1..Sudoku.SIZE)
                    assertTrue(grid.contradiction.isEmpty())
                    val branchAssumptions = assumptions + (assumedCell to grid.values[assumedCell])
                    checkGrid(grid, branchAssumptions)
                    checkBranches(checkNotNull(choice.details).invoke(HintBudget()), branchAssumptions)
                }
            } else {
                val deadEnd = steps.first { it.text.startsWith("There is nowhere") || it.text.startsWith("No digit") }
                assertTrue(checkNotNull(deadEnd.details).invoke(HintBudget()).isNotEmpty())
                val grid = checkNotNull(deadEnd.proofGrid)
                checkGrid(grid, assumptions)
                if (deadEnd.text.startsWith("No digit")) {
                    val blockedCell = grid.contradiction.single()
                    assertEquals(0, grid.values[blockedCell])
                    assertEquals(0, Sudoku.candidates(grid.values, blockedCell))
                } else {
                    val digit = deadEnd.text.substringAfter("put ").substringBefore(' ').toInt()
                    assertEquals(Sudoku.SIZE, grid.contradiction.size)
                    assertTrue(grid.contradiction.all { cell ->
                        grid.values[cell] != digit && (grid.values[cell] != 0 ||
                            Sudoku.candidates(grid.values, cell) and Sudoku.bit(digit) == 0)
                    })
                }
                deadEnds++
                if (assumptions.size > 1) nestedDeadEnds++
            }
        }
        val firstAssumption = checkNotNull(hint.steps.first { it.text.startsWith("Suppose") }.proofGrid)
        checkGrid(firstAssumption, mapOf(3 to 6))
        checkBranches(hint.steps, mapOf(3 to 6))
        val branch = hint.steps.first { it.text.startsWith("What if") }
        assertThrows(HintTimedOut::class.java) { checkNotNull(branch.details).invoke(HintBudget(0)) }
        assertTrue(deadEnds >= 2)
        assertTrue(nestedDeadEnds >= 2)
        assertEquals(0, board[hint.cell])
    }

    @Test fun anExpiredHintBudgetStopsBeforeGivingAnAnswer() {
        val puzzle = board(Guide.PROOF_BOARD)
        assertThrows(HintTimedOut::class.java) { Sudoku.hint(puzzle, HintBudget(0)) }
        assertEquals(Guide.PROOF_BOARD, puzzle.joinToString(""))
    }

    @Test fun aTimeoutStillShowsAnUnreadEliminationAlreadyProved() {
        val puzzle = board(Guide.PROOF_BOARD)
        fun budgetAfterOneElimination(): HintBudget {
            var reads = 0
            return HintBudget(1) { if (reads++ <= 2) 0L else 2_000_000L }
        }
        val hint = checkNotNull(Sudoku.hint(puzzle, budgetAfterOneElimination()))
        assertEquals(listOf(CandidateRemoval(39, 2), CandidateRemoval(40, 2)), hint.removals)
        assertThrows(HintTimedOut::class.java) {
            val crossedOff = IntArray(Sudoku.COUNT).apply { crossOff(hint.removals) }
            Sudoku.hint(puzzle, budgetAfterOneElimination(), crossedOff)
        }
    }

    @Test fun guideExamplesUseValidCandidatesAndHintTerminology() {
        assertEquals(Technique.entries, Guide.order)
        for (technique in Guide.order) {
            val lesson = Guide.lesson(technique)
            assertTrue(lesson.instructions.isNotEmpty())
            assertTrue(lesson.pictures.isNotEmpty())
            for (picture in lesson.pictures) {
                val diagram = picture.diagram
                diagram.board.indices.filter { diagram.notes[it] != 0 }.forEach { cell ->
                    assertEquals(0, diagram.board[cell])
                    assertEquals(diagram.notes[cell], diagram.notes[cell] and Sudoku.candidates(diagram.board, cell))
                }
            }
        }
        val naked = Guide.lesson(Technique.NAKED_SINGLE).pictures.single().diagram
        assertEquals(Sudoku.bit(5), naked.notes[40])
        val hidden = Guide.lesson(Technique.HIDDEN_SINGLE).pictures.single().diagram
        assertEquals(listOf(18), (18..26).filter { hidden.notes[it] and Sudoku.bit(8) != 0 })
        val locked = checkNotNull(Sudoku.hint(board(Guide.LOCKED_BOARD)))
        assertEquals(39, locked.cell)
        assertEquals(7, locked.digit)
        assertEquals(List(2) { Technique.LOCKED_CANDIDATES }, locked.steps.mapNotNull(HintStep::technique))
        val pair = checkNotNull(Sudoku.hint(board(Guide.PAIR_BOARD)))
        assertEquals(Technique.HIDDEN_SINGLE, pair.technique)
        assertTrue(pair.steps.any { it.technique == Technique.NAKED_PAIR })
        assertNotNull(Sudoku.solve(board(Guide.PROOF_BOARD)))
    }

    @Test fun hiddenPairAndXYWingExamplesShowValidEliminations() {
        val pair = Guide.lesson(Technique.HIDDEN_PAIR).pictures.single().diagram
        val pairDigits = Sudoku.bit(1) or Sudoku.bit(5)
        assertEquals(setOf(34, 35), pair.focus)
        assertEquals(setOf(34, 35), pair.group.filter { pair.notes[it] and pairDigits != 0 }.toSet())
        assertEquals(pairDigits or Sudoku.bit(7), pair.notes[34])
        assertEquals(pairDigits or Sudoku.bit(3), pair.notes[35])
        val pairSolution = checkNotNull(Sudoku.uniqueSolution(pair.board))
        assertEquals(setOf(1, 5), pair.focus.map { pairSolution[it] }.toSet())

        val wing = Guide.lesson(Technique.XY_WING).pictures.single().diagram
        val pivot = 31
        val firstPincer = 35
        val secondPincer = 76
        assertEquals(setOf(pivot, firstPincer, secondPincer), wing.focus)
        assertEquals(listOf(3, 7), Sudoku.digitsIn(Sudoku.candidates(wing.board, pivot)))
        assertEquals(listOf(1, 3), Sudoku.digitsIn(Sudoku.candidates(wing.board, firstPincer)))
        assertEquals(listOf(1, 7), Sudoku.digitsIn(Sudoku.candidates(wing.board, secondPincer)))
        assertTrue(firstPincer in Sudoku.peers[pivot] && secondPincer in Sudoku.peers[pivot])
        val eliminations = Sudoku.peers[firstPincer].intersect(Sudoku.peers[secondPincer].toSet())
            .filter { wing.board[it] == 0 && Sudoku.candidates(wing.board, it) and Sudoku.bit(1) != 0 }.toSet()
        assertEquals(setOf(80), eliminations)
        assertEquals(eliminations, wing.crossed)
        assertEquals(Sudoku.bit(1), wing.notes[80])
        assertTrue(checkNotNull(Sudoku.uniqueSolution(wing.board))[80] != 1)
    }

    @Test fun xWingAndSwordfishExamplesShowAllCandidatePositionsAndEliminations() {
        assertRowFish(Technique.X_WING, 1, setOf(2, 8), setOf(0, 6))
        assertRowFish(Technique.SWORDFISH, 2, setOf(0, 4, 8), setOf(0, 3, 7))
    }

    private fun assertRowFish(technique: Technique, digit: Int, rows: Set<Int>, columns: Set<Int>) {
        val diagram = Guide.lesson(technique).pictures.single().diagram
        val mask = Sudoku.bit(digit)
        val candidates = diagram.board.indices.filter { diagram.board[it] == 0 && Sudoku.candidates(diagram.board, it) and mask != 0 }
        val pattern = candidates.filter { it / 9 in rows }.toSet()
        assertEquals(rows, pattern.map { it / 9 }.toSet())
        assertEquals(columns, pattern.map { it % 9 }.toSet())
        assertEquals(pattern, diagram.focus)
        val eliminations = candidates.filter { it / 9 !in rows && it % 9 in columns }.toSet()
        assertTrue(eliminations.isNotEmpty())
        assertEquals(eliminations, diagram.crossed)
        assertEquals(pattern + eliminations, diagram.notes.indices.filter { diagram.notes[it] == mask }.toSet())
        val solution = checkNotNull(Sudoku.uniqueSolution(diagram.board))
        assertTrue(eliminations.none { solution[it] == digit })
    }
}
