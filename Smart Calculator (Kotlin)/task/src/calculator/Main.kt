package calculator

import java.math.BigInteger

const val INVALID_EXPRESSION = "Invalid expression"
const val UNKNOWN_COMMAND = "Unknown command"
const val INVALID_ASSIGNMENT = "Invalid assignment"
const val INVALID_IDENTIFIER = "Invalid identifier"
const val UNKNOWN_VARIABLE = "Unknown variable"
const val HELP_TEXT = "Smart calculator supporting +, -, *, /, ^, parentheses, and variables."
const val EXIT_TEXT = "Bye!"

val identifierRegex = Regex("^[a-zA-Z]+$")
val intLiteralRegex = Regex("^[+-]?\\d+$")
val variables = mutableMapOf<String, BigInteger>()

interface Token {
    data class Number(val value: BigInteger) : Token
    data class Variable(val name: String) : Token
    data class Op(val symbol: Char) : Token
    data object LeftParen : Token
    data object RightParen : Token
}

fun evaluateLine(rawInput: String): String {
    val input = rawInput.trim()
    if (input.isEmpty()) return ""

    if (input.startsWith("/")) {
        return when (input.lowercase()) {
            "/help" -> HELP_TEXT
            "/exit" -> EXIT_TEXT
            else -> UNKNOWN_COMMAND
        }
    }

    if ('=' in input) {
        val parts = input.split('=')
        if (parts.size != 2) return INVALID_ASSIGNMENT

        val name = parts[0].trim()
        val rawValue = parts[1].trim()

        if (!identifierRegex.matches(name)) return INVALID_IDENTIFIER
        if (rawValue.isEmpty()) return  INVALID_ASSIGNMENT

        val value: BigInteger = when {
            intLiteralRegex.matches(rawValue) -> {
                try {
                    rawValue.toBigInteger()
                } catch (_: NumberFormatException) {
                    return INVALID_ASSIGNMENT
                }
            }
            identifierRegex.matches(rawValue) -> variables[rawValue] ?: return UNKNOWN_VARIABLE
            else -> return INVALID_ASSIGNMENT
        }

        variables[name] = value
        return "" // assignment prints nothing
    }

    if (identifierRegex.matches(input)) {
        return variables[input]?.toString() ?: UNKNOWN_VARIABLE
    }

    return evaluateExpression(input, variables)
}

fun evaluateExpression(
    rawInput: String,
    vars: Map<String, BigInteger> = variables): String {
    val tokens = tokenize(rawInput) ?: return INVALID_EXPRESSION
    if (tokens.isEmpty()) return ""

    val postfix = infixToPostfix(tokens) ?: return INVALID_EXPRESSION
    return evalPostfix(postfix, vars) ?: INVALID_EXPRESSION
}

private fun tokenize(input: String): List<Token>? {
    val tokens = mutableListOf<Token>()
    var i = 0
    val n = input.length
    var expectOperand = true

    while (i < n) {
        val ch = input[i]

        when {
            ch.isWhitespace() -> i++

            ch == '(' -> {
                tokens.add(Token.LeftParen)
                expectOperand = true
                i++
            }

            ch == ')' -> {
                if (expectOperand) return null
                tokens.add(Token.RightParen)
                expectOperand = false
                i++
            }

            ch == '+' || ch == '-' -> {
                var minusCount = 0
                while (i < n && (input[i] == '+' || input[i] == '-')) {
                    if (input[i] == '-') minusCount++
                    i++
                }

                // Reject stacked signs immediately followed by *, /, or ^
                if (i < n && input[i] in listOf('*', '/', '^')) return null

                val netOp = if (minusCount % 2 == 1) '-' else '+'
                if (expectOperand) {
                    // Unary sign: treat leading/post-paren/post-op "-x" as "0 - x"
                    if (netOp == '-') {
                        tokens.add(Token.Number(BigInteger.ZERO))
                        tokens.add(Token.Op('-'))
                    }
                    // Unary "+" is a no-op
                } else {
                    tokens.add(Token.Op(netOp))
                }
                expectOperand = true
            }

            ch == '*' || ch == '/' || ch == '^' -> {
                if (expectOperand) return null
                // Disallow stacked *, /, ^ (e.g. ***, //)
                if (i + 1 < n && input[i + 1] in listOf('*', '/', '^')) return null
                tokens.add(Token.Op(ch))
                expectOperand = true
                i++
            }

            ch.isDigit() -> {
                if (!expectOperand) return null
                val start = i
                while (i < n && input[i].isDigit()) i++
                val value = try {
                    input.substring(start, i).toBigInteger()
                } catch (_: NumberFormatException) {
                    return null
                }
                tokens.add(Token.Number(value))
                expectOperand = false
            }

            ch.isLetter() -> {
                if (!expectOperand) return null
                val start = i
                while (i < n && input[i].isLetterOrDigit()) i++
                val name = input.substring(start, i)
                if (!identifierRegex.matches(name)) return null
                tokens.add(Token.Variable(name))
                expectOperand = false
            }

            else -> return null
        }
    }

    if (expectOperand) return null
    return tokens
}

private fun precedence(op: Char): Int = when (op) {
    '+', '-' -> 1
    '*', '/' -> 2
    '^' -> 3
    else -> 0
}

private fun isRightAssociative(op: Char): Boolean = op == '^'

private fun infixToPostfix(tokens: List<Token>): List<Token>? {
    val output = mutableListOf<Token>()
    val stack = ArrayDeque<Token>()

    for (token in tokens) {
        when (token) {
            is Token.Number, is Token.Variable -> output.add(token)

            is Token.LeftParen -> stack.addLast(token)

            is Token.RightParen -> {
                while (stack.isNotEmpty() && stack.last() !is Token.LeftParen) {
                    output.addLast(stack.removeLast())
                }
                if (stack.isEmpty()) return null // unmatched ')'
                stack.removeLast() // discard '('
            }

            is Token.Op -> {
                while (stack.isNotEmpty() && stack.last() is Token.Op) {
                    val top = (stack.last() as Token.Op).symbol
                    val pTop = precedence(top)
                    val pCur = precedence(token.symbol)
                    val shouldPop = if (isRightAssociative(token.symbol)) {
                        pTop > pCur
                    } else {
                        pTop >= pCur
                    }
                    if (shouldPop) {
                        output.addLast(stack.removeLast())
                    } else {
                        break
                    }
                }
                stack.addLast(token)
            }
        }
    }

    while (stack.isNotEmpty()) {
        val top = stack.removeLast()
        if (top is Token.LeftParen) return null // unmatched '('
        output.addLast(top)
    }

    return output
}

private fun evalPostfix(postfix: List<Token>, vars: Map<String, BigInteger>): String? {
    val stack = ArrayDeque<BigInteger>()

    for (token in postfix) {
        when (token) {
            is Token.Number -> stack.addLast(token.value)
            is Token.Variable -> stack.addLast(vars[token.name] ?: return UNKNOWN_VARIABLE)
            is Token.Op -> {
                if (stack.size < 2) return null
                val b = stack.removeLast()
                val a = stack.removeLast()
                val result = when (token.symbol) {
                    '+' -> a + b
                    '-' -> a - b
                    '*' -> a * b
                    '/' -> {
                        if (b == BigInteger.ZERO) return null
                        a / b
                    }
                    '^' -> {
                        if (b < BigInteger.ZERO) return null
                        powBigInteger(a, b)
                    }
                    else -> return null
                }
                stack.addLast(result)
            }
            Token.LeftParen, Token.RightParen -> return null
        }
    }

    return if (stack.size == 1) stack.last().toString() else null
}

private fun powBigInteger(base: BigInteger, exp: BigInteger): BigInteger {
    var result = BigInteger.ONE
    var b = base
    var e = exp
    while (e > BigInteger.ZERO) {
        if ((e and BigInteger.ONE) == BigInteger.ONE) result *= b
        b *= b
        e /= 2.toBigInteger()
    }
    return result
}

fun main() {
    var usrInput = ""

    while (usrInput.lowercase() != "/exit") {
        usrInput = readln()
        val output = evaluateLine(usrInput)
        if (output != "") println(output)
    }
}