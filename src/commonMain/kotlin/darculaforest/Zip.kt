package darculaforest

fun zip(files: List<GeneratedFile>): ByteArray {
  var offset = 0
  val entries = files.map { file ->
    Entry(file.path.encodeToByteArray(), file.bytes, crc32(file.bytes), offset).also { offset += it.localLen }
  }
  val localSize = offset
  val centralSize = entries.sumOf { it.centralLen }
  val out = Writer(ByteArray(localSize + centralSize + EOCD_LEN))

  for (e in entries) out.localFileHeader(e)
  for (e in entries) out.centralDirHeader(e)
  out.endOfCentralDir(entriesOnDisk = entries.size, totalEntries = entries.size, centralSize, centralOffset = localSize)

  check(out.pos == out.buf.size) { "internal: zip size mismatch" }
  return out.buf
}

private class Entry(val name: ByteArray, val data: ByteArray, val crc: UInt, val offset: Int) {
  val uncompressedSize get() = data.size
  val compressedSize get() = uncompressedSize
  val localLen get() = LOCAL_HEADER_LEN + name.size + data.size
  val centralLen get() = CENTRAL_HEADER_LEN + name.size
}

private fun Writer.localFileHeader(e: Entry) {
  u32(LOCAL_FILE_HEADER_SIG)
  entryFields(e)
  bytes(e.name)
  bytes(e.data)
}

private fun Writer.centralDirHeader(e: Entry) {
  u32(CENTRAL_DIR_HEADER_SIG)
  u16(VERSION_MADE_BY)
  entryFields(e)
  u16(NO_COMMENT)
  u16(DISK_0)
  u16(NO_INTERNAL_ATTRS)
  u32(NO_EXTERNAL_ATTRS)
  u32(e.offset)
  bytes(e.name)
}

private fun Writer.entryFields(e: Entry) {
  u16(VERSION_NEEDED)
  u16(GENERAL_PURPOSE_FLAGS)
  u16(METHOD_STORED)
  u16(DOS_TIME)
  u16(DOS_DATE)
  u32(e.crc)
  u32(e.compressedSize)
  u32(e.uncompressedSize)
  u16(e.name.size)
  u16(NO_EXTRA_FIELD)
}

private fun Writer.endOfCentralDir(entriesOnDisk: Int, totalEntries: Int, centralSize: Int, centralOffset: Int) {
  u32(END_OF_CENTRAL_DIR_SIG)
  u16(DISK_0)
  u16(CENTRAL_DIR_START_DISK)
  u16(entriesOnDisk)
  u16(totalEntries)
  u32(centralSize)
  u32(centralOffset)
  u16(NO_COMMENT)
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

private const val NO_EXTRA_FIELD = 0
private const val NO_COMMENT = 0
private const val DISK_0 = 0
private const val CENTRAL_DIR_START_DISK = DISK_0
private const val NO_INTERNAL_ATTRS = 0
private const val NO_EXTERNAL_ATTRS = 0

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
