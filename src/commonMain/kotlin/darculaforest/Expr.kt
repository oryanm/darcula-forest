package darculaforest

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

sealed interface Expr {
  sealed interface Channel : Expr

  sealed interface Scalar : Channel

  sealed interface Color : Expr

  sealed interface CssVar {
    val name: String
  }

  sealed interface Arith : Channel {
    val lhs: Channel
    val op: Op
    val rhs: Channel
  }

  data class Lit(val value: Double) : Scalar

  data object Ident : Channel

  data class Calc(override val lhs: Channel, override val op: Op, override val rhs: Channel) : Arith

  data class ScalarCalc(override val lhs: Scalar, override val op: Op, override val rhs: Scalar) :
    Arith,
    Scalar

  data class Max(val a: Scalar, val b: Scalar) : Scalar

  data class ScalarVar(override val name: String, val value: Scalar) :
    Scalar,
    CssVar {
    constructor(name: String, value: Double) : this(name, Lit(value))

    val resolved: Double get() = eval(value)

    private fun eval(expr: Scalar): Double = when (expr) {
      is Lit        -> expr.value
      is ScalarVar  -> eval(expr.value)
      is ScalarCalc -> expr.op.apply(eval(expr.lhs), eval(expr.rhs))
      is Max        -> maxOf(eval(expr.a), eval(expr.b))
    }
  }

  data class Var(override val name: String, val value: Color) :
    Color,
    CssVar

  data class Oklch(val from: Var?, val l: Channel, val c: Channel, val h: Channel, val alpha: Scalar? = null) : Color

  enum class Op(val sym: String) {
    Plus("+"),
    Minus("-"),
    Mult("*"),
    Div("/"),
    ;

    fun apply(l: Double, r: Double): Double = when (this) {
      Plus  -> l + r
      Minus -> l - r
      Mult  -> l * r
      Div   -> l / r
    }
  }
}

private fun plusOrMinus(d: Double) = if (d >= 0) Expr.Op.Plus else Expr.Op.Minus

operator fun Expr.Channel.plus(d: Double): Expr.Channel = if (d == 0.0) this else Expr.Calc(this, plusOrMinus(d), Expr.Lit(abs(d)))
operator fun Expr.Channel.minus(d: Double): Expr.Channel = plus(-d)
operator fun Expr.Channel.plus(s: Expr.Scalar): Expr.Channel = Expr.Calc(this, Expr.Op.Plus, s)
operator fun Expr.Channel.minus(s: Expr.Scalar): Expr.Channel = Expr.Calc(this, Expr.Op.Minus, s)

operator fun Expr.Scalar.plus(d: Double): Expr.Scalar = if (d == 0.0) this else Expr.ScalarCalc(this, plusOrMinus(d), Expr.Lit(abs(d)))
operator fun Expr.Scalar.minus(d: Double): Expr.Scalar = plus(-d)
operator fun Expr.Scalar.plus(s: Expr.Scalar): Expr.Scalar = Expr.ScalarCalc(this, Expr.Op.Plus, s)
operator fun Expr.Scalar.minus(s: Expr.Scalar): Expr.Scalar = Expr.ScalarCalc(this, Expr.Op.Minus, s)
operator fun Expr.Scalar.times(d: Double): Expr.Scalar = Expr.ScalarCalc(this, Expr.Op.Mult, Expr.Lit(d))

operator fun Expr.Scalar.div(d: Double): Expr.Scalar {
  require(d != 0.0) { "division by zero" }
  return Expr.ScalarCalc(this, Expr.Op.Div, Expr.Lit(d))
}

operator fun Double.minus(e: Expr.Scalar): Expr.Scalar = Expr.ScalarCalc(Expr.Lit(this), Expr.Op.Minus, e)
operator fun Double.plus(e: Expr.Scalar): Expr.Scalar = Expr.ScalarCalc(Expr.Lit(this), Expr.Op.Plus, e)

fun max(a: Expr.Scalar, b: Double): Expr.Scalar = Expr.Max(a, Expr.Lit(b))

val l: Expr.Channel = Expr.Ident
val c: Expr.Channel = Expr.Ident
val h: Expr.Channel = Expr.Ident

fun oklch(l: Double, c: Double, h: Double, alpha: Double? = null): Expr.Oklch =
  Expr.Oklch(null, Expr.Lit(l), Expr.Lit(c), Expr.Lit(h), alpha?.let(Expr::Lit))

fun oklch(l: Double, c: Double, h: Expr.Scalar, alpha: Double? = null): Expr.Oklch =
  Expr.Oklch(null, Expr.Lit(l), Expr.Lit(c), h, alpha?.let(Expr::Lit))

fun oklch(l: Expr.Scalar, c: Double, h: Expr.Scalar, alpha: Double? = null): Expr.Oklch =
  Expr.Oklch(null, l, Expr.Lit(c), h, alpha?.let(Expr::Lit))

fun oklch(l: Expr.Scalar, c: Expr.Scalar, h: Expr.Scalar, alpha: Double? = null): Expr.Oklch =
  Expr.Oklch(null, l, c, h, alpha?.let(Expr::Lit))

fun oklch(l: Double, c: Expr.Scalar, h: Double, alpha: Double? = null): Expr.Oklch =
  Expr.Oklch(null, Expr.Lit(l), c, Expr.Lit(h), alpha?.let(Expr::Lit))

fun oklch(l: Double, c: Expr.Scalar, h: Expr.Scalar, alpha: Double? = null): Expr.Oklch =
  Expr.Oklch(null, Expr.Lit(l), c, h, alpha?.let(Expr::Lit))

fun oklch(from: Expr.Var, l: Expr.Channel, c: Expr.Channel, h: Expr.Channel, alpha: Double? = null): Expr.Oklch =
  Expr.Oklch(from, l, c, h, alpha?.let(Expr::Lit))

private fun fmtNum(value: Double, precision: Int): String {
  val s = fmtFixed(value, precision)
  return if ('.' in s) s.trimEnd('0').trimEnd('.') else s
}

private fun calcPrecision(channel: Char): Int = when (channel) {
  'l' -> 2
  'c' -> 3
  'h' -> 0
  else -> error("unknown channel '$channel'")
}

private fun fmtTopLit(v: Double, channel: Char): String = when (channel) {
  'l' -> "${(v * 100).roundToInt()}%"
  'c' -> fmtFixed(v, 3)
  'h' -> v.roundToInt().toString()
  else -> error("unknown channel '$channel'")
}

private fun fmtInside(expr: Expr.Channel, channel: Char): String = when (expr) {
  is Expr.Lit       -> fmtNum(expr.value, calcPrecision(channel))
  is Expr.Ident     -> channel.toString()
  is Expr.ScalarVar -> "var(--${expr.name})"
  is Expr.Arith     -> "${fmtOperand(expr.lhs, expr.op, channel)} ${expr.op.sym} ${fmtOperand(expr.rhs, expr.op, channel, rhs = true)}"
  is Expr.Max       -> "max(${fmtInside(expr.a, channel)}, ${fmtInside(expr.b, channel)})"
}

private fun fmtOperand(e: Expr.Channel, parentOp: Expr.Op, channel: Char, rhs: Boolean = false): String {
  val s = fmtInside(e, channel)
  val grouped = e is Expr.Arith && when (e.op) {
    Expr.Op.Plus, Expr.Op.Minus -> parentOp == Expr.Op.Mult || parentOp == Expr.Op.Div || (rhs && parentOp == Expr.Op.Minus)
    Expr.Op.Mult, Expr.Op.Div   -> rhs && parentOp == Expr.Op.Div
  }
  return if (grouped) "($s)" else s
}

private fun fmtChannel(expr: Expr.Channel, channel: Char): String = when (expr) {
  is Expr.Lit       -> fmtTopLit(expr.value, channel)
  is Expr.Ident     -> channel.toString()
  is Expr.ScalarVar -> "var(--${expr.name})"
  is Expr.Arith     -> "calc(${fmtInside(expr, channel)})"
  is Expr.Max       -> fmtInside(expr, channel)
}

fun fmtL(expr: Expr.Channel): String = fmtChannel(expr, 'l')
fun fmtC(expr: Expr.Channel): String = fmtChannel(expr, 'c')
fun fmtH(expr: Expr.Channel): String = fmtChannel(expr, 'h')

private fun fmtAlpha(expr: Expr.Scalar): String = when (expr) {
  is Expr.Lit        -> fmtNum(expr.value, 3)
  is Expr.ScalarVar  -> "var(--${expr.name})"
  is Expr.ScalarCalc -> "calc(${cssOf(expr)})"
  is Expr.Max        -> cssOf(expr)
}

fun cssOf(expr: Expr.Scalar): String = when (expr) {
  is Expr.Lit        -> fmtNum(expr.value, 3)
  is Expr.ScalarVar  -> "var(--${expr.name})"
  is Expr.ScalarCalc -> "calc(${cssOf(expr.lhs)} ${expr.op.sym} ${cssOf(expr.rhs)})"
  is Expr.Max        -> "max(${cssOf(expr.a)}, ${cssOf(expr.b)})"
}

fun cssOf(color: Expr.Color): String = when (color) {
  is Expr.Var   -> "var(--${color.name})"

  is Expr.Oklch -> {
    val head = color.from?.let { "from var(--${color.from.name}) " } ?: ""
    val body = "${fmtL(color.l)} ${fmtC(color.c)} ${fmtH(color.h)}"
    val tail = color.alpha?.let { " / ${fmtAlpha(it)}" } ?: ""
    "oklch($head$body$tail)"
  }
}

fun hexDigits(oklch: Expr.Oklch): String {
  val resolved = resolveOklch(oklch)
  val hRad = resolved.h * PI / 180.0
  val a = resolved.c * cos(hRad)
  val b = resolved.c * sin(hRad)

  val lLin = resolved.l + 0.3963377774 * a + 0.2158037573 * b
  val mLin = resolved.l - 0.1055613458 * a - 0.0638541728 * b
  val sLin = resolved.l - 0.0894841775 * a - 1.291485548 * b

  val lmsL = lLin * lLin * lLin
  val lmsM = mLin * mLin * mLin
  val lmsS = sLin * sLin * sLin

  val lr = +4.0767416621 * lmsL - 3.3077115913 * lmsM + 0.2309699292 * lmsS
  val lg = -1.2684380046 * lmsL + 2.6097574011 * lmsM - 0.3413193965 * lmsS
  val lb = -0.0041960863 * lmsL - 0.7034186147 * lmsM + 1.7076147010 * lmsS

  val rgb = hex2(srgb(lr)) + hex2(srgb(lg)) + hex2(srgb(lb))
  val alpha = resolved.alpha?.let { hex2((it.coerceIn(0.0, 1.0) * 255).roundToInt()) } ?: ""

  return "$rgb$alpha"
}

fun absoluteOklchOf(v: Expr.Var): String {
  val r = resolveOklch(oklchOf(v))
  val tail = r.alpha?.let { " / ${fmtFixed(it, 3)}" } ?: ""
  return "oklch(${fmtFixed(r.l, 6)} ${fmtFixed(r.c, 6)} ${fmtFixed(r.h, 3)}$tail)"
}

private data class ResolvedOklch(val l: Double, val c: Double, val h: Double, val alpha: Double?)

private fun resolveOklch(color: Expr.Oklch): ResolvedOklch {
  val parent = color.from?.let { resolveOklch(oklchOf(it)) }
  val alpha = color.alpha?.let { resolveChannel(it, parent?.alpha) } ?: parent?.alpha

  return ResolvedOklch(
    resolveChannel(color.l, parent?.l),
    resolveChannel(color.c, parent?.c),
    resolveChannel(color.h, parent?.h),
    alpha,
  )
}

private fun resolveChannel(expr: Expr.Channel, parent: Double?): Double = when (expr) {
  is Expr.Lit       -> expr.value
  is Expr.Ident     -> parent ?: error("Ident requires parent channel")
  is Expr.ScalarVar -> expr.resolved
  is Expr.Arith     -> expr.op.apply(resolveChannel(expr.lhs, parent), resolveChannel(expr.rhs, parent))
  is Expr.Max       -> maxOf(resolveChannel(expr.a, parent), resolveChannel(expr.b, parent))
}

// Defined purely in terms of IEEE multiply + round-half-even, which behave identically on the
// JVM and in JS, so the browser build emits exactly the same bytes as `./gradlew run`.

fun fmtFixed(v: Double, decimals: Int): String {
  require(v.isFinite()) { "cannot format $v" }
  val scaled = round(v * POW10[decimals]).toLong()
  val digits = abs(scaled).toString().padStart(decimals + 1, '0')
  val intPart = digits.dropLast(decimals)
  val frac = if (decimals > 0) ".${digits.takeLast(decimals)}" else ""
  return (if (scaled < 0) "-" else "") + intPart + frac
}

fun hex2(v: Int): String {
  require(v in 0..255) { "hex2 expects 0..255, got $v" }
  return v.toString(16).padStart(2, '0')
}

private val POW10 = LongArray(10).also {
  var p = 1L
  for (i in it.indices) {
    it[i] = p
    p *= 10
  }
}

data class OklchValue(val l: Double, val c: Double, val h: Double) {
  override fun toString() = "oklch(${fmtFixed(l * 100, 1)}% ${fmtFixed(c, 3)} ${fmtFixed(h, 1)})"
}

fun oklchOfHex(hex: String): OklchValue {
  val s = hex.removePrefix("#")
  require(s.length == 6) { "expected 6-digit hex, got '$hex'" }
  val lr = linear(s.substring(0, 2).toInt(16) / 255.0)
  val lg = linear(s.substring(2, 4).toInt(16) / 255.0)
  val lb = linear(s.substring(4, 6).toInt(16) / 255.0)

  val lmsL = cbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb)
  val lmsM = cbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb)
  val lmsS = cbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb)

  val okL = 0.2104542553 * lmsL + 0.7936177850 * lmsM - 0.0040720468 * lmsS
  val okA = 1.9779984951 * lmsL - 2.4285922050 * lmsM + 0.4505937099 * lmsS
  val okB = 0.0259040371 * lmsL + 0.7827717662 * lmsM - 0.8086757660 * lmsS

  val c = kotlin.math.sqrt(okA * okA + okB * okB)
  val h = (kotlin.math.atan2(okB, okA) * 180.0 / PI).let { if (it < 0) it + 360.0 else it }
  return OklchValue(okL, c, h)
}

private fun linear(c: Double): Double =
  if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

private fun srgb(channel: Double): Int {
  val v = channel.coerceIn(0.0, 1.0)
  val s = if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1.0 / 2.4) - 0.055
  return (s * 255).roundToInt()
}
