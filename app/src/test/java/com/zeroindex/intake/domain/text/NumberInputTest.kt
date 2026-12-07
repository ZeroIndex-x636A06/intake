package com.zeroindex.intake.domain.text

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NumberInputTest {
    @Test fun `a comma or a point is the decimal separator`() {
        assertThat(NumberInput.parse("102,5")).isEqualTo(102.5)
        assertThat(NumberInput.parse("1,5")).isEqualTo(1.5)
        assertThat(NumberInput.parse("1.5")).isEqualTo(1.5)
        assertThat(NumberInput.parse(" 8,5 ")).isEqualTo(8.5)
        assertThat(NumberInput.parse("5.")).isEqualTo(5.0)
        assertThat(NumberInput.parse(".5")).isEqualTo(0.5)
    }

    @Test fun `blank, several separators, signs and letters do not parse`() {
        listOf("", "  ", ".", ",", "1,2,3", "1.2.3", "1,2.3", "-5", "+5", "1e3", "abc", "1 5").forEach {
            assertThat(NumberInput.parse(it)).isNull()
        }
    }

    @Test fun `positive parsing also refuses zero`() {
        assertThat(NumberInput.parsePositive("0")).isNull()
        assertThat(NumberInput.parsePositive("0,0")).isNull()
        assertThat(NumberInput.parsePositive("-5")).isNull()
        assertThat(NumberInput.parsePositive("0,5")).isEqualTo(0.5)
    }

    @Test fun `typing a comma keeps the magnitude and is stored as a point`() {
        var text = ""
        "102,5".forEach { text = NumberInput.decimal(text, text + it) }
        assertThat(text).isEqualTo("102.5")
        assertThat(NumberInput.parse(text)).isEqualTo(102.5)
    }

    @Test fun `an edit that would add a second separator, a minus or a letter is refused whole`() {
        assertThat(NumberInput.decimal("1,5", "1,5,")).isEqualTo("1,5")
        assertThat(NumberInput.decimal("1.5", "1.5.")).isEqualTo("1.5")
        assertThat(NumberInput.decimal("", "-")).isEqualTo("")
        assertThat(NumberInput.decimal("5", "-5")).isEqualTo("5")
        assertThat(NumberInput.decimal("5", "5a")).isEqualTo("5")
        assertThat(NumberInput.decimal("12", "12345678901", 9)).isEqualTo("12")
    }

    @Test fun `a negative sign is only taken where it is allowed`() {
        assertThat(NumberInput.decimal("", "-", allowNegative = true)).isEqualTo("-")
        assertThat(NumberInput.decimal("-", "-0,5", allowNegative = true)).isEqualTo("-0.5")
        assertThat(NumberInput.decimal("1", "1-", allowNegative = true)).isEqualTo("1")
    }

    @Test fun `integer fields reject the separator instead of dropping it into the number`() {
        assertThat(NumberInput.integer("1", "1,")).isEqualTo("1")
        assertThat(NumberInput.integer("15", "15.")).isEqualTo("15")
        assertThat(NumberInput.integer("1", "15")).isEqualTo("15")
        assertThat(NumberInput.integer("", "-3")).isEqualTo("")
        assertThat(NumberInput.integer("123", "1234", 3)).isEqualTo("123")
        assertThat(NumberInput.parseInt("12")).isEqualTo(12)
        assertThat(NumberInput.parseInt("1,5")).isNull()
        assertThat(NumberInput.parseInt("")).isNull()
    }
}
