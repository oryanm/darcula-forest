package darculaforest

import java.io.File

fun main(args: Array<String>) {
  if (args.firstOrNull() == "hex") {
    args.drop(1).forEach { println("#${it.removePrefix("#")} → ${oklchOfHex(it)}") }
    return
  }
  println("Generated:")
  for (file in generateAll()) {
    File(OUT_DIR, file.path).apply { parentFile.mkdirs() }.writeBytes(file.bytes)
    println("  $OUT_DIR/${file.path}")
  }
}

val OUT_DIR = File("darcula")
