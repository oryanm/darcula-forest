package darculaforest

fun zip(files: List<GeneratedFile>): ByteArray {
  val names = files.map { it.path.encodeToByteArray() }
  val datas = files.map { it.bytes }
  val crcs = datas.map(::crc32)

  val localSize = names.indices.sumOf { LOCAL_HEADER_LEN + names[it].size + datas[it].size }
  val centralSize = names.sumOf { CENTRAL_HEADER_LEN + it.size }
  val out = Writer(ByteArray(localSize + centralSize + EOCD_LEN))

  for (i in names.indices) {
    out.u32(LOCAL_FILE_HEADER_SIG)
    out.u16(VERSION_NEEDED)
    out.u16(GENERAL_PURPOSE_FLAGS)
    out.u16(METHOD_STORED)
    out.u16(DOS_TIME)
    out.u16(DOS_DATE)
    out.u32(crcs[i])
    out.u32(datas[i].size)
    out.u32(datas[i].size)
    out.u16(names[i].size)
    out.u16(0)
    out.bytes(names[i])
    out.bytes(datas[i])
  }

  var localOffset = 0
  for (i in names.indices) {
    out.u32(CENTRAL_DIR_HEADER_SIG)
    out.u16(VERSION_MADE_BY)
    out.u16(VERSION_NEEDED)
    out.u16(GENERAL_PURPOSE_FLAGS)
    out.u16(METHOD_STORED)
    out.u16(DOS_TIME)
    out.u16(DOS_DATE)
    out.u32(crcs[i])
    out.u32(datas[i].size)
    out.u32(datas[i].size)
    out.u16(names[i].size)
    out.u16(0)
    out.u16(0)
    out.u16(0)
    out.u16(0)
    out.u32(0)
    out.u32(localOffset)
    out.bytes(names[i])
    localOffset += LOCAL_HEADER_LEN + names[i].size + datas[i].size
  }

  out.u32(END_OF_CENTRAL_DIR_SIG)
  out.u16(0)
  out.u16(0)
  out.u16(files.size)
  out.u16(files.size)
  out.u32(centralSize)
  out.u32(localSize)
  out.u16(0)

  check(out.pos == out.buf.size) { "internal: zip size mismatch" }
  return out.buf
}

private const val LOCAL_HEADER_LEN = 30
private const val CENTRAL_HEADER_LEN = 46
private const val EOCD_LEN = 22

private const val LOCAL_FILE_HEADER_SIG = 0x04034b50
private const val CENTRAL_DIR_HEADER_SIG = 0x02014b50
private const val END_OF_CENTRAL_DIR_SIG = 0x06054b50

private const val VERSION_NEEDED = 10            // 1.0 — plain STORED entries need nothing newer
private const val VERSION_MADE_BY = 20           // upper byte 0 = MS-DOS attrs, lower byte = spec 2.0
private const val GENERAL_PURPOSE_FLAGS = 0x0800 // bit 11: file names are UTF-8
private const val METHOD_STORED = 0

// Fixed MS-DOS timestamp: 1980-01-01 00:00:00 (the earliest representable).
// date = (year-1980) << 9 | month << 5 | day ; time = hour << 11 | minute << 5 | second/2
private const val DOS_DATE = (0 shl 9) or (1 shl 5) or 1
private const val DOS_TIME = 0

@OptIn(ExperimentalUnsignedTypes::class)
private val CRC_TABLE = UIntArray(256) { n ->
  var c = n.toUInt()
  repeat(8) { c = if (c and 1u != 0u) 0xEDB88320u xor (c shr 1) else c shr 1 }
  c
}

@OptIn(ExperimentalUnsignedTypes::class)
internal fun crc32(data: ByteArray): UInt {
  var c = UInt.MAX_VALUE
  for (b in data) c = CRC_TABLE[((c xor b.toUInt()) and 0xFFu).toInt()] xor (c shr 8)
  return c.inv()
}

private class Writer(val buf: ByteArray) {
  var pos = 0

  fun u16(v: Int) {
    buf[pos++] = v.toByte()
    buf[pos++] = (v ushr 8).toByte()
  }

  fun u32(v: UInt) = u32(v.toInt())

  fun u32(v: Int) {
    u16(v)
    u16(v ushr 16)
  }

  fun bytes(b: ByteArray) {
    b.copyInto(buf, pos)
    pos += b.size
  }
}
