package dev.numerictext.sample

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private val precision = MathContext.DECIMAL128
private val angleFunctions = listOf("sin", "cos", "tan")
private const val operators = "+−×÷"

internal fun calculate(expression: String, degrees: Boolean = true): BigDecimal =
    ExpressionParser(expression.replace('−', '-'), degrees).parse()

internal fun editCalculation(expression: String, key: String, startFresh: Boolean): String {
    val current = if (startFresh && (key.first().isDigit() || key in listOf(".", "π", "e", "()"))) "" else expression
    val last = current.lastOrNull()
    val complete = last != null && (last.isDigit() || last in ")πe%²!")
    val next = when {
        key == "AC" -> ""
        key == "⌫" -> current.dropLast(1)
        key == "()" -> when {
            complete && current.count { it == '(' } > current.count { it == ')' } -> "$current)"
            complete -> "$current×("
            else -> "$current("
        }
        key == "√" || key in angleFunctions -> if (complete) "$key($current)" else "$current$key("
        key == "x²" -> if (complete) "($current)²" else current
        key == "±" -> when {
            current.startsWith("−(") && current.endsWith(')') -> current.substring(2, current.lastIndex)
            complete -> "−($current)"
            current.isEmpty() -> "−"
            else -> current
        }
        key == "%" -> if (complete && last != '%') "$current%" else current
        key == "!" -> if (complete && last != '!') "$current!" else current
        key.singleOrNull()?.let { it in operators } == true -> when {
            key == "−" && (last == null || last in "(×÷") -> "$current−"
            last == null || last == '(' || current == "−" -> current
            last in operators -> current.trimEnd { it in operators } + key
            else -> current + key
        }
        key == "π" || key == "e" -> if (complete) "$current×$key" else current + key
        key == "." -> when {
            last != null && last in ")πe%²!" -> "$current×0."
            current.takeLastWhile { it.isDigit() || it == '.' }.contains('.') -> current
            last?.isDigit() == true -> "$current."
            else -> "${current}0."
        }
        last != null && last in ")πe%²!" -> "$current×$key"
        current == "0" -> key
        else -> current + key
    }
    return if (next.length <= 96) next else expression
}

internal fun BigDecimal.calculatorNumber(): String {
    val number = round(MathContext(16)).stripTrailingZeros()
    val digitsBeforeDot = number.precision() - number.scale()
    if (digitsBeforeDot > 20 || digitsBeforeDot < -8) return number.toEngineeringString().replace('-', '−')
    val plain = number.abs().toPlainString()
    val integer = plain.substringBefore('.')
    val fractional = plain.substringAfter('.', "")
    val grouped = integer.reversed().chunked(3).joinToString(",").reversed()
    val sign = if (number.signum() < 0) "−" else ""
    return sign + grouped + if (fractional.isEmpty()) "" else ".$fractional"
}

private class ExpressionParser(private val expression: String, private val degrees: Boolean) {
    private var index = 0

    fun parse(): BigDecimal {
        val result = sum()
        require(index == expression.length)
        return result
    }

    private fun sum(): BigDecimal {
        var value = product()
        while (true) {
            value = when {
                take('+') -> value.add(product(), precision)
                take('−') || take('-') -> value.subtract(product(), precision)
                else -> return value
            }
        }
    }

    private fun product(): BigDecimal {
        var value = unary()
        while (true) {
            value = when {
                take('×') -> value.multiply(unary(), precision)
                take('÷') -> value.divide(unary(), precision)
                else -> return value
            }
        }
    }

    private fun unary(): BigDecimal {
        if (take('−') || take('-')) return unary().negate()
        val function = angleFunctions.firstOrNull { expression.startsWith(it, index) }
        if (function != null) {
            index += function.length
            val angle = unary().toDouble().let { if (degrees) Math.toRadians(it) else it }
            val value = when (function) {
                "sin" -> sin(angle)
                "cos" -> cos(angle)
                else -> {
                    if (kotlin.math.abs(cos(angle)) < 1e-14) throw ArithmeticException("Undefined tangent")
                    tan(angle)
                }
            }
            if (!value.isFinite()) throw ArithmeticException("Invalid angle")
            return BigDecimal.valueOf(if (kotlin.math.abs(value) < 1e-14) 0.0 else value).round(MathContext(15))
        }
        if (take('√')) {
            val root = sqrt(unary().toDouble())
            if (!root.isFinite()) throw ArithmeticException("Invalid square root")
            return BigDecimal.valueOf(root)
        }
        var value = primary()
        while (true) {
            value = when {
                take('%') -> value.movePointLeft(2)
                take('²') -> value.multiply(value, precision)
                take('!') -> factorial(value)
                else -> return value
            }
        }
    }

    private fun primary(): BigDecimal {
        if (take('(')) {
            val value = sum()
            require(take(')'))
            return value
        }
        if (take('π')) return BigDecimal("3.141592653589793238462643383279503")
        if (take('e')) return BigDecimal("2.718281828459045235360287471352662")
        val start = index
        while (expression.getOrNull(index)?.let { it.isDigit() || it == '.' } == true) index++
        if (take('E')) {
            if (!take('+')) take('-')
            while (expression.getOrNull(index)?.isDigit() == true) index++
        }
        return expression.substring(start, index).toBigDecimal(precision)
    }

    private fun factorial(value: BigDecimal): BigDecimal {
        val whole = value.intValueExact()
        if (whole !in 0..170) throw ArithmeticException("Factorial out of range")
        return (2..whole).fold(BigDecimal.ONE) { product, factor -> product.multiply(factor.toBigDecimal(), precision) }
    }

    private fun take(token: Char): Boolean {
        if (expression.getOrNull(index) != token) return false
        index++
        return true
    }
}
