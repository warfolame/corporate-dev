package io.github.warfolame.moveorder.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MoveDetailsTest {

    private static MoveDetails withPhone(String phone) {
        return new MoveDetails("Aigerim Sadykova", phone, "Abay 10", "Dostyk 5", 3, 6, 4, false);
    }

    /** The list shows only the first two and the last two digits: enough to tell two customers apart. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', textBlock = """
            +7 701 555 0101 | +7 7** *** **01
            87015550101     | 87*******01
            +7 (701) 555-01-99 | +7 (7**) ***-**-99
            """)
    void phoneIsMaskedForTheList(String phone, String masked) {
        assertEquals(masked, withPhone(phone).maskedPhone());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "call me", "123", "+7 701 555 0101 ext 5"})
    void somethingThatIsNotAPhoneIsRejected(String phone) {
        assertThrows(IllegalArgumentException.class, () -> withPhone(phone));
    }

    @Test
    void textIsStrippedAndTheDefaultTitleIsBuiltFromIt() {
        MoveDetails details = new MoveDetails("  Dana ", " +7 705 555 0177 ", " Rozybakiev 120 ", "Timiryazev 42 ",
                2, 9, 6, true);

        assertEquals("Dana", details.customerName());
        assertEquals("+7 705 555 0177", details.customerPhone());
        assertEquals("2-room: Rozybakiev 120 -> Timiryazev 42", details.defaultTitle());
    }

    @Test
    void blankAddressAndOutOfRangeNumbersAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new MoveDetails("Dana", "+7 705 555 0177", " ", "Timiryazev 42", 2, 9, 6, true));
        assertThrows(IllegalArgumentException.class,
                () -> new MoveDetails("Dana", "+7 705 555 0177", "Abay 10", "Timiryazev 42", 0, 9, 6, true));
        assertThrows(IllegalArgumentException.class,
                () -> new MoveDetails("Dana", "+7 705 555 0177", "Abay 10", "Timiryazev 42", 2, 9, 41, true));
    }
}
