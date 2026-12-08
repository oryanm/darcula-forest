package darculaforest

import kotlin.test.Test
import kotlin.test.assertEquals

class ExprTest {
  private val k = Expr.ScalarVar("k", 0.5)

  @Test
  fun `negative literals keep their sign inside calc`() {
    assertEquals("calc(-0.1 + var(--k))", fmtL(-0.1 + k))
    assertEquals("calc(var(--k) * -2)", fmtH(k * -2.0))
    assertEquals("max(var(--k), -0.1)", fmtC(max(k, -0.1)))
    assertEquals("calc(l + -0.1)", fmtL(l + Expr.Lit(-0.1)))
    assertEquals("calc(-0.1 + 0.2)", fmtL(Expr.Lit(-0.1) + 0.2))
  }

  @Test
  fun `subtracting a sum keeps its parentheses`() {
    assertEquals("calc(l - (var(--k) + 0.1))", fmtL(l - (k + 0.1)))
    assertEquals("calc(0.5 - (var(--k) + 0.1))", fmtL(0.5 - (k + 0.1)))
  }

  @Test
  fun `dividing by a product or quotient keeps its parentheses`() {
    assertEquals("calc(var(--k) / (var(--k) * 2))", fmtH(Expr.ScalarCalc(k, Expr.Op.Div, k * 2.0)))
    assertEquals("calc(var(--k) / (var(--k) / 2))", fmtH(Expr.ScalarCalc(k, Expr.Op.Div, k / 2.0)))
    assertEquals("calc(var(--k) * 2 / 4)", fmtH(k * 2.0 / 4.0))
  }
}
