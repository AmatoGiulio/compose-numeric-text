package dev.numerictext.sample

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CalculatorMathTest {
    @Test fun respectsOperatorPrecedenceAndParentheses() {
        assertEquals("14", calculate("2+3×4").calculatorNumber())
        assertEquals("20", calculate("(2+3)×4").calculatorNumber())
        assertEquals("−6", calculate("2×−3").calculatorNumber())
    }

    @Test fun evaluatesDecimalsPercentAndUnaryFunctions() {
        assertEquals("0.3", calculate("0.1+0.2").calculatorNumber())
        assertEquals("5", calculate("200×2.5%").calculatorNumber())
        assertEquals("16", calculate("(√(16))²").calculatorNumber())
        assertEquals("3.141592653589793", calculate("π").calculatorNumber())
    }

    @Test fun handlesIncompleteExpressionsAndArithmeticErrors() {
        assertThrows(IllegalArgumentException::class.java) { calculate("(3+2") }
        assertThrows(ArithmeticException::class.java) { calculate("5÷0") }
        assertThrows(ArithmeticException::class.java) { calculate("√(−1)") }
    }

    @Test fun scientificKeysUseTheSelectedAngleUnit() {
        assertEquals("0.5", calculate("sin(30)").calculatorNumber())
        assertEquals("−1", calculate("cos(π)", degrees = false).calculatorNumber())
        assertEquals("120", calculate("5!").calculatorNumber())
        assertEquals("2.718281828459045", calculate("e").calculatorNumber())
        assertThrows(ArithmeticException::class.java) { calculate("tan(90)") }
    }

    @Test fun keypadEditsAnExpressionAndStartsFreshAfterEquals() {
        val keys = listOf("()", "2", "+", "3", "()", "×", "4")
        assertEquals("(2+3)×4", keys.fold("") { value, key -> editCalculation(value, key, false) })
        assertEquals("7", editCalculation("5×5", "7", true))
        assertEquals("2+", editCalculation("2×−", "+", false))
        assertEquals("12.3", editCalculation("12.3", ".", false))
    }
}
