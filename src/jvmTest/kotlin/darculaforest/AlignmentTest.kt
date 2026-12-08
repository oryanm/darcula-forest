package darculaforest

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Three or more consecutive lines at one indent that share a separator form a table once any row pads before it.
 * The table's column is where most padded rows put the separator, and every row must reach it. A blank line ends a table, a comment line doesn't.
 */
class AlignmentTest {
    private val separators = mapOf(
        "->"      to Regex("""\s(?<sep>->)\s"""),
        "="       to Regex("""\s(?<sep>=)\s"""),
        "to"      to Regex("""\s(?<sep>to)\s"""),
        "//"      to Regex("""\S\s+(?<sep>//)"""),
        "2nd arg" to Regex("""\w\("[^"]*",\s+(?<sep>\S)"""),
    )

    private class Row(val line: Int, val col: Int, val headEnd: Int)

    private fun tables(lines: List<String>, separator: Regex): List<List<Row>> {
        val tables = mutableListOf<List<Row>>()
        var block = mutableListOf<Row>()
        var prevIndent = -1
        lines.forEachIndexed { i, line ->
            val stripped = line.trimStart()
            val indent = line.length - stripped.length
            if (stripped.startsWith("//") && indent == prevIndent) return@forEachIndexed
            val isRow = stripped.isNotEmpty() && !stripped.startsWith("//") && !stripped.endsWith("(") && !stripped.endsWith("{")
            val sep = if (isRow) separator.find(line)?.groups?.get("sep") else null
            if (sep == null || indent != prevIndent) {
                if (block.size >= 3) tables += block
                block = mutableListOf()
            }
            if (sep != null) {
                val col = sep.range.first
                block += Row(i + 1, col, line.substring(0, col).trimEnd().length)
            }
            prevIndent = indent
        }
        if (block.size >= 3) tables += block
        return tables
    }

    @Test
    fun `aligned tables stay aligned`() {
        val problems = File("src").walk().filter { it.extension == "kt" }.sorted().flatMap { file ->
            val lines = file.readLines()
            separators.flatMap { (name, separator) ->
                tables(lines, separator).filter { table -> table.any { it.col - it.headEnd > 1 } }.flatMap { table ->
                    val padded = table.filter { it.col - it.headEnd > 1 }
                    val target = padded.groupingBy { it.col }.eachCount().entries.sortedBy { it.key }.maxBy { it.value }.key
                    table
                        .filter { it.col < target || (it.col > target && it.col - it.headEnd == 1) }
                        .map { "${file.path}:${it.line}: '$name' at column ${it.col + 1}, the table uses ${target + 1}" }
                }
            }
        }.toList()
        assertTrue(problems.isEmpty(), problems.joinToString("\n", prefix = "Misaligned table rows:\n"))
    }
}
