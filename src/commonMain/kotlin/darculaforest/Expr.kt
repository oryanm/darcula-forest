package darculaforest

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

// CSS declaration-value grammar, mirrored as a sealed hierarchy.
// Every palette value is an Expr:
//   Lit     — number literal (0.55, 0.110, 128)
//   Ident   — channel passthrough marker (l, c, h inside relative oklch)
//   Var     — var(--name); the bound value is itself an Expr
//   Calc    — calc(lhs op rhs)
//   Max     — max(a, b)
//   Oklch   — oklch(l c h [/ a]) or oklch(from var(--x) l c h [/ a])

sealed class Expr {
    data class Lit(val value: Double) : Expr()

    data object Ident : Expr()

    data class Calc(val lhs: Expr, val op: Op, val rhs: Expr) : Expr()

    data class Max(val a: Expr, val b: Expr) : Expr()

    data class Var(val name: String, val value: Expr) : Expr() {
        constructor(name: String, value: Double) : this(name, Lit(value))

        /** Numeric resolution — only valid for scalar Vars (Lit / scalar-Var / Calc of those). */
        val resolved: Double get() = eval(value)

        private fun eval(expr: Expr): Double = when (expr) {
            is Lit   -> expr.value
            is Var   -> eval(expr.value)
            is Calc  -> expr.op.apply(eval(expr.lhs), eval(expr.rhs))
            is Max   -> maxOf(eval(expr.a), eval(expr.b))
            is Ident -> error("Ident (channel passthrough) not allowed in a Var value")
            is Oklch -> error("cannot resolve color Var '$name' to a scalar")
        }
    }

    data class Oklch(val from: Var?, val l: Expr, val c: Expr, val h: Expr, val alpha: Expr? = null) : Expr()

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

    operator fun plus(d: Double): Expr = addLit(d)
    operator fun minus(d: Double): Expr = addLit(-d)

    operator fun times(d: Double): Expr {
        requireAddable()
        return Calc(this, Op.Mult, Lit(d))
    }

    operator fun div(d: Double): Expr {
        requireAddable()
        require(d != 0.0) { "division by zero" }
        return Calc(this, Op.Div, Lit(d))
    }

    operator fun plus(v: Var): Expr {
        requireAddable()
        require(v.value !is Oklch) { "cannot add color Var '${v.name}' as operand" }
        return Calc(this, Op.Plus, v)
    }

    operator fun minus(v: Var): Expr {
        requireAddable()
        require(v.value !is Oklch) { "cannot subtract color Var '${v.name}' as operand" }
        return Calc(this, Op.Minus, v)
    }

    private fun requireAddable() {
        require(this is Ident || this is Calc || (this is Var && value !is Oklch)) {
            "cannot add/subtract from $this"
        }
    }

    private fun addLit(d: Double): Expr {
        requireAddable()
        if (d == 0.0) return this
        return if (d >= 0) {
            Calc(this, Op.Plus, Lit(d))
        } else {
            Calc(this, Op.Minus, Lit(-d))
        }
    }
}

/** `0.5 - var(--x)`: a literal on the left of a scalar expression. */
operator fun Double.minus(e: Expr): Expr {
    require((e is Expr.Var && e.value !is Expr.Oklch) || e is Expr.Calc) { "cannot subtract $e from a literal" }
    return Expr.Calc(Expr.Lit(this), Expr.Op.Minus, e)
}

operator fun Double.plus(e: Expr): Expr {
    require((e is Expr.Var && e.value !is Expr.Oklch) || e is Expr.Calc) { "cannot add $e to a literal" }
    return Expr.Calc(Expr.Lit(this), Expr.Op.Plus, e)
}

/** CSS `max(a, b)`: floor an expression at a literal. */
fun max(a: Expr, b: Double): Expr = Expr.Max(a, Expr.Lit(b))

// Channel identity markers — used like CSS's l, c, h keywords
val l: Expr = Expr.Ident
val c: Expr = Expr.Ident
val h: Expr = Expr.Ident

// ── oklch() factories ─────────────────────────────────────────────

fun oklch(l: Double, c: Double, h: Double, alpha: Double? = null): Expr.Oklch =
    Expr.Oklch(null, Expr.Lit(l), Expr.Lit(c), Expr.Lit(h), alpha?.let(Expr::Lit))

fun oklch(l: Double, c: Double, h: Expr, alpha: Double? = null): Expr.Oklch =
    Expr.Oklch(null, Expr.Lit(l), Expr.Lit(c), h, alpha?.let(Expr::Lit))

fun oklch(l: Expr, c: Double, h: Expr, alpha: Double? = null): Expr.Oklch =
    Expr.Oklch(null, l, Expr.Lit(c), h, alpha?.let(Expr::Lit))

fun oklch(l: Expr, c: Expr, h: Expr, alpha: Double? = null): Expr.Oklch =
    Expr.Oklch(null, l, c, h, alpha?.let(Expr::Lit))

fun oklch(l: Double, c: Expr, h: Double, alpha: Double? = null): Expr.Oklch =
    Expr.Oklch(null, Expr.Lit(l), c, Expr.Lit(h), alpha?.let(Expr::Lit))

fun oklch(l: Double, c: Expr, h: Expr, alpha: Double? = null): Expr.Oklch =
    Expr.Oklch(null, Expr.Lit(l), c, h, alpha?.let(Expr::Lit))

fun oklch(from: Expr.Var, l: Expr, c: Expr, h: Expr, alpha: Double? = null): Expr.Oklch =
    Expr.Oklch(from, l, c, h, alpha?.let(Expr::Lit))

// ── Number formatting ─────────────────────────────────────────────

private fun fmtNum(value: Double, precision: Int): String {
    val s = fmtFixed(value, precision)
    return if ('.' in s) s.trimEnd('0').trimEnd('.') else s
}

// Precision per channel for literal deltas inside calc().
private fun calcPrecision(channel: Char): Int = when (channel) {
    'l' -> 2
    'c' -> 3
    'h' -> 0
    else -> error("unknown channel '$channel'")
}

// Top-level literal formatting: lightness as %, hue as int, chroma with 3 decimals.
private fun fmtTopLit(v: Double, channel: Char): String = when (channel) {
    'l' -> "${(v * 100).roundToInt()}%"
    'c' -> fmtFixed(v, 3)
    'h' -> v.roundToInt().toString()
    else -> error("unknown channel '$channel'")
}

private fun fmtInside(expr: Expr, channel: Char): String = when (expr) {
    is Expr.Lit   -> fmtNum(abs(expr.value), calcPrecision(channel))
    is Expr.Ident -> channel.toString()
    is Expr.Var   -> "var(--${expr.name})"
    is Expr.Calc  -> "${fmtOperand(expr.lhs, expr.op, channel)} ${expr.op.sym} ${fmtOperand(expr.rhs, expr.op, channel)}"
    is Expr.Max   -> "max(${fmtInside(expr.a, channel)}, ${fmtInside(expr.b, channel)})"
    is Expr.Oklch -> error("Oklch not allowed in channel expression")
}

// Parenthesize an additive sub-expression under * or / so precedence survives the flattening.
private fun fmtOperand(e: Expr, parentOp: Expr.Op, channel: Char): String {
    val s = fmtInside(e, channel)
    val additive = e is Expr.Calc && (e.op == Expr.Op.Plus || e.op == Expr.Op.Minus)
    val tight = parentOp == Expr.Op.Mult || parentOp == Expr.Op.Div
    return if (additive && tight) "($s)" else s
}

private fun fmtChannel(expr: Expr, channel: Char): String = when (expr) {
    is Expr.Lit   -> fmtTopLit(expr.value, channel)
    is Expr.Ident -> channel.toString()
    is Expr.Var   -> "var(--${expr.name})"
    is Expr.Calc  -> "calc(${fmtInside(expr, channel)})"
    is Expr.Max   -> fmtInside(expr, channel)
    is Expr.Oklch -> error("Oklch not allowed in channel expression")
}

fun fmtL(expr: Expr): String = fmtChannel(expr, 'l')
fun fmtC(expr: Expr): String = fmtChannel(expr, 'c')
fun fmtH(expr: Expr): String = fmtChannel(expr, 'h')

private fun fmtAlpha(expr: Expr): String = when (expr) {
    is Expr.Lit   -> fmtNum(expr.value, 3)
    is Expr.Var   -> "var(--${expr.name})"
    is Expr.Calc  -> "calc(${cssOf(expr)})"
    is Expr.Max   -> cssOf(expr)
    is Expr.Ident -> error("Ident not allowed in alpha")
    is Expr.Oklch -> error("Oklch not allowed in alpha")
}

// ── CSS output for top-level var declarations ─────────────────────

/** Formats the value side of `--name: <value>;`. Dispatches on Expr type. */
fun cssOf(expr: Expr): String = when (expr) {
    is Expr.Lit   -> fmtNum(expr.value, 3)

    is Expr.Var   -> "var(--${expr.name})"

    is Expr.Calc  -> "calc(${cssOf(expr.lhs)} ${expr.op.sym} ${cssOf(expr.rhs)})"

    is Expr.Max   -> "max(${cssOf(expr.a)}, ${cssOf(expr.b)})"

    is Expr.Oklch -> {
        val head = expr.from?.let { "from var(--${expr.from.name}) " } ?: ""
        val body = "${fmtL(expr.l)} ${fmtC(expr.c)} ${fmtH(expr.h)}"
        val tail = expr.alpha?.let { " / ${fmtAlpha(it)}" } ?: ""
        "oklch($head$body$tail)"
    }

    is Expr.Ident -> error("Ident not allowed at top level")
}

// ── Hex computation (oklch → sRGB) ────────────────────────────────

fun hexOf(oklch: Expr.Oklch): String {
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

/**
 * Absolute `oklch(L C H [/ a])` with every channel resolved to a number, e.g. `oklch(0.250000 0.010000 128.000)`.
 */
fun absoluteOklchOf(v: Expr.Var): String {
    val r = resolveOklch(unwrapOklch(v))
    val tail = r.alpha?.let { " / ${fmtFixed(it, 3)}" } ?: ""
    return "oklch(${fmtFixed(r.l, 6)} ${fmtFixed(r.c, 6)} ${fmtFixed(r.h, 3)}$tail)"
}

private data class ResolvedOklch(val l: Double, val c: Double, val h: Double, val alpha: Double?)

private fun resolveOklch(color: Expr.Oklch): ResolvedOklch {
    val parent = color.from?.let { resolveOklch(unwrapOklch(it)) }
    val alpha = color.alpha?.let { resolveChannel(it, parent?.alpha) } ?: parent?.alpha

    return ResolvedOklch(
        resolveChannel(color.l, parent?.l),
        resolveChannel(color.c, parent?.c),
        resolveChannel(color.h, parent?.h),
        alpha,
    )
}

private fun unwrapOklch(v: Expr.Var): Expr.Oklch = when (val x = v.value) {
    is Expr.Oklch -> x
    is Expr.Var   -> unwrapOklch(x)
    else          -> error("Var '${v.name}' does not wrap an Oklch")
}

private fun resolveChannel(expr: Expr, parent: Double?): Double = when (expr) {
    is Expr.Lit   -> expr.value
    is Expr.Ident -> parent ?: error("Ident requires parent channel")
    is Expr.Var   -> expr.resolved
    is Expr.Calc  -> expr.op.apply(resolveChannel(expr.lhs, parent), resolveChannel(expr.rhs, parent))
    is Expr.Max   -> maxOf(resolveChannel(expr.a, parent), resolveChannel(expr.b, parent))
    is Expr.Oklch -> error("Oklch not allowed in channel expression")
}

// ── Portable fixed-point formatting ───────────────────────────────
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

/** `%02x` for an 8-bit channel value. */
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

// ── Inverse: sRGB hex → oklch (for picking constants from reference hexes) ──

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
