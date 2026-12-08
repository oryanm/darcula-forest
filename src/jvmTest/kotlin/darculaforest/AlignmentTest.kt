package darculaforest

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class AlignmentTest {
  private val separators = mapOf(
    "->"      to Regex("""\s(?<sep>->)\s"""),
    "="       to Regex("""\s(?<sep>=)\s"""),
    "to"      to Regex("""\s(?<sep>to)\s"""),
    "//"      to Regex("""\S\s+(?<sep>//)"""),
    "2nd arg" to Regex("""\w\("[^"]*",\s+(?<sep>\S)"""),
  )

  private class Row(val line: Int, val col: Int, val headEnd: Int) {
    val isPadded get() = col - headEnd > 1
  }

  private val minTableRows = 3

  private fun runsOfRows(lines: List<String>, separator: Regex): List<List<Row>> {
    val runs = mutableListOf<List<Row>>()
    var run = mutableListOf<Row>()
    var prevIndent = -1
    lines.forEachIndexed { i, line ->
      val stripped = line.trimStart()
      val indent = line.length - stripped.length
      val isCommentInsideRun = stripped.startsWith("//") && indent == prevIndent
      if (isCommentInsideRun) return@forEachIndexed
      val isRow = stripped.isNotEmpty() && !stripped.startsWith("//") && !stripped.endsWith("(") && !stripped.endsWith("{")
      val sep = if (isRow) separator.find(line)?.groups?.get("sep") else null
      if (sep == null || indent != prevIndent) {
        runs += run
        run = mutableListOf()
      }
      if (sep != null) {
        val col = sep.range.first
        run += Row(i + 1, col, line.substring(0, col).trimEnd().length)
      }
      prevIndent = indent
    }
    runs += run
    return runs
  }

  private fun tables(lines: List<String>, separator: Regex) =
    runsOfRows(lines, separator).filter { run -> run.size >= minTableRows && run.any { it.isPadded } }

  private fun columnMostPaddedRowsUse(table: List<Row>) =
    table.filter { it.isPadded }.groupingBy { it.col }.eachCount().entries.sortedBy { it.key }.maxBy { it.value }.key

  @Test
  fun `aligned tables stay aligned`() {
    val problems = File("src").walk().filter { it.extension == "kt" }.sorted().flatMap { file ->
      val lines = file.readLines()
      separators.flatMap { (name, separator) ->
        tables(lines, separator).flatMap { table ->
          val target = columnMostPaddedRowsUse(table)
          val short = table.filter { it.col < target }
          val overflowing = table.filter { it.col > target && !it.isPadded }
          (short + overflowing)
            .sortedBy { it.line }
            .map { "${file.path}:${it.line}: '$name' at column ${it.col + 1}, the table uses ${target + 1}" }
        }
      }
    }.toList()
    assertTrue(problems.isEmpty(), problems.joinToString("\n", prefix = "Misaligned table rows:\n"))
  }
}
