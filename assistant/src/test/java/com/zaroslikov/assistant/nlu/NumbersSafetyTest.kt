package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test

class NumbersSafetyTest {
    private fun numbers(text: String) = tokenizeRu(text).mapNotNull { it.number }

    @Test fun groupedDigitsAreCheckedBeforeRoundingOrScaling() {
        assertTrue(tokenizeRu("за 9 007 199 254 740 993 ₽").any { it.precisionLost })
        assertTrue(tokenizeRu("по 0,10000000000000001 тыс.").any { it.precisionLost })
        assertFalse(tokenizeRu("по 0,1000 тыс.").any { it.precisionLost })
    }

    @Test fun minusRemainsPartOfAmount() {
        assertEquals(listOf(-2.0), numbers("Добавь минус 2 килограмма сыра"))
        assertEquals(listOf(-7.0), numbers("Собрал −7 яиц"))
        assertEquals(listOf(-3.5), numbers("Добавь -3,5л молока"))
        assertEquals(listOf(-50.0), numbers("по минус пятьдесят рублей"))
        assertEquals(listOf(-1500.0), numbers("за -1 500 ₽"))
        assertEquals(listOf("пол-литра"), tokenizeRu("пол-литра").map { it.text })
    }

    @Test fun scaleBindsToTheNumberBeforeTheCurrency() {
        assertEquals(listOf(1500.0), numbers("за 1,5 тысячи рублей"))
        assertEquals(listOf(1001.0), numbers("за 1,001 тыс. рублей"))
        assertEquals(listOf(2500000.0), numbers("2.5 млн"))
        assertEquals(listOf(1500000.0), numbers("полтора миллиона"))
        assertEquals(listOf(0.0), numbers("ноль тысяч"))
        assertEquals(listOf(1500000.0), numbers("за 1 500 000₽"))
        assertEquals("руб", tokenizeRu("90₽").last().text)
        assertEquals(listOf(3.0, 400.0), numbers("продал 3 400"))
        assertTrue(numbers("9".repeat(400)).single().isInfinite())
    }

    @Test fun conversionPreservesDimensionsAndRejectsOverflow() {
        assertEquals(1.25, Units.convert(1250.0, Suffix.GRAM, Suffix.KILOGRAM)!!, 0.0)
        assertEquals(0.5, Units.convert(500.0, Suffix.MILLILITRES, Suffix.LITERS)!!, 0.0)
        assertEquals(250000.0, Units.convert(0.25, Suffix.TONS, Suffix.GRAM)!!, 0.0)
        assertEquals(4.0, Units.convert(4.0, Suffix.PIECES, Suffix.PIECES)!!, 0.0)
        assertNull(Units.convert(1.0, Suffix.LITERS, Suffix.KILOGRAM))
        assertNull(Units.convert(1.0, Suffix.HEADS, Suffix.PIECES))
        assertNull(Units.convert(Double.MAX_VALUE, Suffix.TONS, Suffix.GRAM))
        assertNull(Units.convert(Double.MIN_VALUE, Suffix.GRAM, Suffix.TONS))
        assertNull(Units.convert(Double.NaN, Suffix.LITERS, Suffix.LITERS))
    }
}
