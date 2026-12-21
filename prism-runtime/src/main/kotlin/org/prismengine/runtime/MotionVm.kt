// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class MotionInput(val symbol: String) {
    Time("t"), PointerX("px"), PointerY("py"), Press("press"), Checked("checked"),
    DragX("dx"), DragY("dy"), VelocityX("vx"), VelocityY("vy"), Enter("enter"),
    Index("i"), Count("n"), Row("row"), Column("col"), Exit("exit"), Live("live"),
    DistRank("distRank"), DistNorm("distNorm"), Direction("direction"),
}

/** Allocate one workspace per rendering owner and reuse it across frames and channels. */
class MotionWorkspace {
    internal val stack = FloatArray(MotionProgram.INSTRUCTION_LIMIT)
    internal val inputs = FloatArray(MotionInput.entries.size)
    operator fun set(input: MotionInput, value: Float) { inputs[input.ordinal] = value }
}

private const val CONSTANT = 0
private const val INPUT = 1
private const val NEGATE = 2
private const val ADD = 3
private const val SUBTRACT = 4
private const val MULTIPLY = 5
private const val DIVIDE = 6

private enum class Intrinsic(val symbol: String, val arity: Int) {
    Pow("pow", 2), Exp("exp", 1), Sin("sin", 1), Cos("cos", 1), Abs("abs", 1),
    Min("min", 2), Max("max", 2), Clamp("clamp", 3), Step("step", 2),
    Smoothstep("smoothstep", 3), Bezier("cubicBezier", 5), Spring("spring", 4), Decay("decay", 1),
}

private val INTRINSICS = Intrinsic.entries.toTypedArray()
private const val FIRST_INTRINSIC = 7

class MotionProgram private constructor(private val code: FloatArray, val instructionCount: Int) {
    fun evaluate(workspace: MotionWorkspace): Float {
        val stack = workspace.stack
        var top = 0
        var pc = 0
        val end = instructionCount * 2
        while (pc < end) {
            val op = code[pc++].toInt()
            val argument = code[pc++]
            if (op == CONSTANT || op == INPUT) {
                stack[top++] = if (op == CONSTANT) argument else workspace.inputs[argument.toInt()]
                continue
            }
            val intrinsic = if (op >= FIRST_INTRINSIC) INTRINSICS[op - FIRST_INTRINSIC] else null
            val arity = intrinsic?.arity ?: if (op == NEGATE) 1 else 2
            top -= arity
            val a = stack[top]
            val b = if (arity >= 2) stack[top + 1] else 0f
            val c = if (arity >= 3) stack[top + 2] else 0f
            val result = when (op) {
                NEGATE -> -a
                ADD -> a + b
                SUBTRACT -> a - b
                MULTIPLY -> a * b
                DIVIDE -> if (b == 0f) 0f else a / b
                else -> when (intrinsic!!) {
                    Intrinsic.Pow -> a.pow(b)
                    Intrinsic.Exp -> exp(a)
                    Intrinsic.Sin -> sin(a)
                    Intrinsic.Cos -> cos(a)
                    Intrinsic.Abs -> abs(a)
                    Intrinsic.Min -> min(a, b)
                    Intrinsic.Max -> max(a, b)
                    Intrinsic.Clamp -> min(max(a, b), max(b, c))
                    Intrinsic.Step -> if (b < a) 0f else 1f
                    Intrinsic.Smoothstep -> {
                        val t = if (a == b) 0f else ((c - a) / (b - a)).coerceIn(0f, 1f)
                        t * t * (3f - 2f * t)
                    }
                    Intrinsic.Bezier -> bezier(a, b, c, stack[top + 3], stack[top + 4])
                    Intrinsic.Spring -> spring(workspace.inputs[0], a, b, c, stack[top + 3])
                    Intrinsic.Decay -> decay(workspace.inputs[0], a)
                }
            }
            stack[top++] = if (result.isFinite()) result.coerceIn(-MAX_VALUE, MAX_VALUE) else 0f
        }
        return stack[0]
    }

    companion object {
        const val INSTRUCTION_LIMIT = 64
        private const val MAX_VALUE = 1_000_000f
        fun compile(expression: String, parameters: Map<String, Float> = emptyMap()): MotionProgram =
            Parser(expression, parameters).compile()
    }

    private class Parser(private val source: String, private val parameters: Map<String, Float>) {
        private val code = FloatArray(INSTRUCTION_LIMIT * 2)
        private var count = 0
        private var cursor = 0

        fun compile(): MotionProgram {
            require(source.length in 1..2048) { "Invalid motion expression length" }
            expression(0)
            space()
            require(cursor == source.length) { "Unexpected motion token at ${cursor + 1}" }
            return MotionProgram(code, count)
        }

        private fun emit(op: Int, argument: Float = 0f) {
            require(count < INSTRUCTION_LIMIT) { "Motion instruction limit exceeded" }
            code[count * 2] = op.toFloat()
            code[count * 2 + 1] = argument
            count++
        }

        private fun space() { while (cursor < source.length && source[cursor].isWhitespace()) cursor++ }

        private fun take(char: Char): Boolean {
            space()
            if (source.getOrNull(cursor) != char) return false
            cursor++
            return true
        }

        private fun expression(depth: Int) {
            term(depth)
            while (true) {
                val operator = when {
                    take('+') -> ADD
                    take('-') -> SUBTRACT
                    else -> return
                }
                term(depth)
                emit(operator)
            }
        }

        private fun term(depth: Int) {
            atom(depth)
            while (true) {
                val operator = when {
                    take('*') -> MULTIPLY
                    take('/') -> DIVIDE
                    else -> return
                }
                atom(depth)
                emit(operator)
            }
        }

        private fun atom(depth: Int) {
            require(depth < 32) { "Motion expression nesting limit exceeded" }
            when {
                take('-') -> {
                    atom(depth + 1)
                    emit(NEGATE)
                }
                take('(') -> {
                    expression(depth + 1)
                    require(take(')')) { "Expected ')' at ${cursor + 1}" }
                }
                source.getOrNull(cursor)?.let { it.isDigit() || it == '.' } == true -> {
                    val number = NUMBER.matchAt(source, cursor) ?: error("Invalid number at ${cursor + 1}")
                    cursor += number.value.length
                    val value = number.value.toFloat()
                    require(value.isFinite() && abs(value) <= MAX_VALUE) { "Motion constant out of range" }
                    emit(CONSTANT, value)
                }
                else -> name(depth)
            }
        }

        private fun name(depth: Int) {
            val match = IDENTIFIER.matchAt(source, cursor) ?: error("Expected motion term at ${cursor + 1}")
            val name = match.value
            cursor += name.length
            if (take('(')) {
                val function = INTRINSICS.firstOrNull { it.symbol == name }
                    ?: error("Unknown motion function: $name")
                repeat(function.arity) { index ->
                    if (index > 0) require(take(',')) { "Expected ',' in $name" }
                    expression(depth + 1)
                }
                require(take(')')) { "Expected ')' in $name" }
                emit(FIRST_INTRINSIC + function.ordinal)
                return
            }
            val input = MotionInput.entries.firstOrNull { it.symbol == name }
            if (input != null) emit(INPUT, input.ordinal.toFloat())
            else {
                val value = parameters[name] ?: error("Unknown motion input: $name")
                require(value.isFinite() && abs(value) <= MAX_VALUE) { "Motion parameter out of range: $name" }
                emit(CONSTANT, value)
            }
        }
    }
}

private val NUMBER = Regex("""(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")
private val IDENTIFIER = Regex("[a-zA-Z_][a-zA-Z_0-9]*")

private fun bezier(x1: Float, y1: Float, x2: Float, y2: Float, t: Float): Float {
    val progress = t.coerceIn(0f, 1f)
    if (progress == 0f || progress == 1f) return progress
    var low = 0f
    var high = 1f
    repeat(14) {
        val mid = (low + high) * 0.5f
        if (cubic(x1.coerceIn(0f, 1f), x2.coerceIn(0f, 1f), mid) < progress) low = mid else high = mid
    }
    return cubic(y1, y2, (low + high) * 0.5f)
}

private fun cubic(a: Float, b: Float, t: Float): Float {
    val u = 1f - t
    return 3f * u * u * t * a + 3f * u * t * t * b + t * t * t
}

private fun spring(time: Float, mass: Float, stiffness: Float, damping: Float, velocity: Float): Float {
    if (mass <= 0f || stiffness <= 0f || damping < 0f) return 0f
    val t = time.coerceAtLeast(0f)
    val shift = damping / (2f * mass)
    val discriminant = stiffness / mass - shift * shift
    val offset = when {
        discriminant > 0.00001f -> {
            val omega = sqrt(discriminant)
            exp(-shift * t) * (-cos(omega * t) + (velocity - shift) / omega * sin(omega * t))
        }
        discriminant < -0.00001f -> {
            val spread = sqrt(-discriminant)
            val slow = -shift + spread
            val fast = -shift - spread
            val coefficient = (velocity + fast) / (2f * spread)
            coefficient * exp(slow * t) - (1f + coefficient) * exp(fast * t)
        }
        else -> exp(-shift * t) * (-1f + (velocity - shift) * t)
    }
    return 1f + offset
}

private fun decay(time: Float, friction: Float): Float {
    val t = time.coerceAtLeast(0f)
    return exp(-friction.coerceAtLeast(0f) * t)
}
