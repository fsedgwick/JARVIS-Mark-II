package com.google.ai.edge.gallery.ui.llmchat

import java.math.BigDecimal
import java.math.MathContext

// Match a complete two-operand question only. Never answer a fragment of a longer expression.
private val arithmetic = Regex(
    """(?:(?:what is|what['’]?s|calculate|compute|solve|how much is)\s+)?""" +
        """(-?\d{1,30}(?:\.\d{1,12})?)\s*(multiplied by|times|[x×*]|plus|\+|minus|-|divided by|[÷/])\s*""" +
        """(-?\d{1,30}(?:\.\d{1,12})?)(?:\s*(?:equals|=))?"""
)

internal fun arithmeticAnswer(input: String): String? {
    val question=input.lowercase().trim(' ',',','?','!','.','\n').replace(Regex("\\s+")," ")
    val (left,op,right)=arithmetic.matchEntire(question)?.destructured ?: return null
    val a=BigDecimal(left)
    val b=BigDecimal(right)
    fun BigDecimal.display()=stripTrailingZeros().toPlainString()
    return when(op) {
        "plus","+" -> (a+b).display()
        "minus","-" -> (a-b).display()
        "divided by","÷","/" -> {
            if (b.signum()==0) return "Division by zero is undefined."
            val quotient=a.divide(b,MathContext.DECIMAL128)
            if ((quotient*b).compareTo(a)==0) quotient.display()
            else "Approximately ${quotient.round(MathContext(10)).display()}"
        }
        else -> (a*b).display()
    }
}
