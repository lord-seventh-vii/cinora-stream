package com.example.together

/**
 * A small QR code maker (byte mode, error correction level M, versions 1 to 10, up to about
 * 200 characters): enough for a room's join link. Based on the public QR code specification.
 */
object QrCode {
  private val ECC_PER_BLOCK = intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26)
  private val BLOCKS = intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5)

  /** Rows of dark (true) and light modules, or null if the text is too long. */
  fun encode(text: String): Array<BooleanArray>? {
    val bytes = text.toByteArray(Charsets.UTF_8)
    var ver = 1
    while (ver <= 10) {
      val ccBits = if (ver <= 9) 8 else 16
      if (4 + ccBits + bytes.size * 8 <= dataCodewords(ver) * 8) break
      ver++
    }
    if (ver > 10) return null
    // Data bits.
    val bits = ArrayList<Boolean>()
    fun put(v: Int, n: Int) { for (i in n - 1 downTo 0) bits.add((v ushr i) and 1 != 0) }
    put(4, 4)
    put(bytes.size, if (ver <= 9) 8 else 16)
    bytes.forEach { put(it.toInt() and 0xFF, 8) }
    val cap = dataCodewords(ver) * 8
    put(0, minOf(4, cap - bits.size))
    while (bits.size % 8 != 0) bits.add(false)
    var pad = 0xEC
    while (bits.size < cap) { put(pad, 8); pad = if (pad == 0xEC) 0x11 else 0xEC }
    val data = IntArray(bits.size / 8) { i -> (0 until 8).fold(0) { acc, b -> (acc shl 1) or (if (bits[i * 8 + b]) 1 else 0) } }
    val all = addEcc(data, ver)

    val size = ver * 4 + 17
    val m = Array(size) { BooleanArray(size) }
    val f = Array(size) { BooleanArray(size) }
    fun set(x: Int, y: Int, dark: Boolean) { m[y][x] = dark; f[y][x] = true }

    // Timing lines.
    for (i in 0 until size) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
    // Finder patterns.
    fun finder(cx: Int, cy: Int) {
      for (dy in -4..4) for (dx in -4..4) {
        val x = cx + dx; val y = cy + dy
        if (x in 0 until size && y in 0 until size) {
          val d = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
          set(x, y, d != 2 && d != 4)
        }
      }
    }
    finder(3, 3); finder(size - 4, 3); finder(3, size - 4)
    // Alignment patterns.
    val pos = alignment(ver, size)
    val last = pos.size - 1
    for (i in pos.indices) for (j in pos.indices) {
      if ((i == 0 && j == 0) || (i == 0 && j == last) || (i == last && j == 0)) continue
      for (dy in -2..2) for (dx in -2..2) set(pos[i] + dx, pos[j] + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
    }
    // Reserve the format areas (drawn properly after masking), and the version areas.
    format(m, f, size, 0, ::set)
    if (ver >= 7) {
      var rem = ver
      repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
      val vb = (ver shl 12) or rem
      for (i in 0 until 18) {
        val bit = (vb ushr i) and 1 != 0
        val a = size - 11 + i % 3; val b = i / 3
        set(a, b, bit); set(b, a, bit)
      }
    }
    // Data, in the zigzag order.
    var i = 0
    var right = size - 1
    while (right >= 1) {
      if (right == 6) right = 5
      for (vert in 0 until size) {
        for (j in 0..1) {
          val x = right - j
          val upward = ((right + 1) and 2) == 0
          val y = if (upward) size - 1 - vert else vert
          if (!f[y][x] && i < all.size * 8) {
            m[y][x] = (all[i ushr 3] ushr (7 - (i and 7))) and 1 != 0
            i++
          }
        }
      }
      right -= 2
    }
    // Mask 0: flip where (x + y) is even.
    for (y in 0 until size) for (x in 0 until size) if (!f[y][x] && (x + y) % 2 == 0) m[y][x] = !m[y][x]
    format(m, f, size, 0, ::set)
    return m
  }

  private fun rawModules(ver: Int): Int {
    var r = (16 * ver + 128) * ver + 64
    if (ver >= 2) {
      val n = ver / 7 + 2
      r -= (25 * n - 10) * n - 55
      if (ver >= 7) r -= 36
    }
    return r
  }

  private fun dataCodewords(ver: Int) = rawModules(ver) / 8 - ECC_PER_BLOCK[ver - 1] * BLOCKS[ver - 1]

  private fun alignment(ver: Int, size: Int): IntArray {
    if (ver == 1) return IntArray(0)
    val n = ver / 7 + 2
    val step = (ver * 8 + n * 3 + 5) / (n * 4 - 4) * 2
    val out = IntArray(n)
    out[0] = 6
    var p = size - 7
    for (k in n - 1 downTo 1) { out[k] = p; p -= step }
    return out
  }

  /** Format bits for level M and [mask], both copies, plus the always-dark module. */
  private fun format(m: Array<BooleanArray>, f: Array<BooleanArray>, size: Int, mask: Int, set: (Int, Int, Boolean) -> Unit) {
    val data = (0 shl 3) or mask // level M = 0b00
    var rem = data
    repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
    val bits = ((data shl 10) or rem) xor 0x5412
    fun b(i: Int) = (bits ushr i) and 1 != 0
    for (i in 0..5) set(8, i, b(i))
    set(8, 7, b(6)); set(8, 8, b(7)); set(7, 8, b(8))
    for (i in 9 until 15) set(14 - i, 8, b(i))
    for (i in 0 until 8) set(size - 1 - i, 8, b(i))
    for (i in 8 until 15) set(8, size - 15 + i, b(i))
    set(8, size - 8, true)
  }

  private fun addEcc(data: IntArray, ver: Int): IntArray {
    val numBlocks = BLOCKS[ver - 1]
    val eccLen = ECC_PER_BLOCK[ver - 1]
    val raw = rawModules(ver) / 8
    val numShort = numBlocks - raw % numBlocks
    val shortLen = raw / numBlocks
    val div = divisor(eccLen)
    val blocks = ArrayList<IntArray>()
    var k = 0
    for (i in 0 until numBlocks) {
      val len = shortLen - eccLen + if (i < numShort) 0 else 1
      val dat = data.copyOfRange(k, k + len)
      k += len
      val ecc = remainder(dat, div)
      val block = IntArray(shortLen + 1)
      // Short blocks get a placeholder byte so every block lines up.
      var w = 0
      for (d in dat) block[w++] = d
      if (i < numShort) w++
      for (e in ecc) block[w++] = e
      blocks += block
    }
    val out = ArrayList<Int>(raw)
    for (i in 0..shortLen) {
      for ((j, blk) in blocks.withIndex()) {
        if (i != shortLen - eccLen || j >= numShort) out += blk[i]
      }
    }
    return out.toIntArray()
  }

  private fun mul(x: Int, y: Int): Int {
    var z = 0
    for (i in 7 downTo 0) {
      z = (z shl 1) xor ((z ushr 7) * 0x11D)
      z = z xor (((y ushr i) and 1) * x)
    }
    return z
  }

  private fun divisor(degree: Int): IntArray {
    val r = IntArray(degree)
    r[degree - 1] = 1
    var root = 1
    for (i in 0 until degree) {
      for (j in 0 until degree) {
        r[j] = mul(r[j], root)
        if (j + 1 < degree) r[j] = r[j] xor r[j + 1]
      }
      root = mul(root, 0x02)
    }
    return r
  }

  private fun remainder(data: IntArray, div: IntArray): IntArray {
    val r = IntArray(div.size)
    for (b in data) {
      val factor = b xor r[0]
      System.arraycopy(r, 1, r, 0, r.size - 1)
      r[r.size - 1] = 0
      for (i in r.indices) r[i] = r[i] xor mul(div[i], factor)
    }
    return r
  }
}
