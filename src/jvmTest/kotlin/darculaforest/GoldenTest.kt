package darculaforest

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GoldenTest {
  @Test
  fun `generated output matches committed darcula directory`() {
    for (f in generateAll()) {
      val committed = File(OUT_DIR, f.path)
      assertTrue(committed.exists(), "missing $committed — run ./gradlew run")
      assertEquals(f.text, committed.readText(), "$committed is stale — run ./gradlew run")
    }
  }

  @Test
  fun `no unexpected files in generated directory`() {
    val expected = generateAll().map { it.path }.toSet()
    val actual = OUT_DIR.walk().filter { it.isFile && !it.name.startsWith(".") }.map { it.relativeTo(OUT_DIR).path }.toSet()
    assertEquals(expected, actual, "darcula/ must contain only generator output")
  }

  @Test
  fun `hex roundtrips through oklch`() {
    for (hex in listOf("20231e", "acafa9", "5a792c", "ff0000", "000000", "ffffff")) {
      val o = oklchOfHex(hex)
      assertEquals(hex, hexDigits(oklch(o.l, o.c, o.h)), "roundtrip $hex")
    }
  }
}
