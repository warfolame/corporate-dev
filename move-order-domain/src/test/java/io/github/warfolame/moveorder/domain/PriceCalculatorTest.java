package io.github.warfolame.moveorder.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The tariff of application.yaml ({@code app.pricing}), computed by hand in each row. */
class PriceCalculatorTest {

    private final PriceCalculator calculator = new PriceCalculator(new Tariff(20_000, 15_000, 5, 400, 1_500, 20));

    @ParameterizedTest(name = "{0} rooms, {1} km, floor {2}, elevator={3} -> {4} KZT, deposit {5}")
    @CsvSource(delimiter = '|', textBlock = """
            3 | 6  | 4 | false | 78900 | 15800
            2 | 5  | 9 | true  | 50000 | 10000
            1 | 0  | 1 | false | 35000 | 7000
            3 | 10 | 1 | false | 67000 | 13400
            10 | 2000 | 40 | false | 1553000 | 310600
            """)
    void totalAndDeposit(int rooms, int km, int floor, boolean elevator, long total, long deposit) {
        Quote quote = calculator.quote(rooms, km, floor, elevator);

        assertEquals(total, quote.totalKzt());
        assertEquals(deposit, quote.depositKzt());
        assertEquals(total, quote.lines().stream().mapToLong(QuoteLine::amountKzt).sum(), "the lines add up to the total");
    }

    @Test
    void everyLineSaysWhereItsMoneyComesFrom() {
        List<QuoteLine> lines = calculator.quote(3, 6, 4, false).lines();

        assertEquals(List.of(
                new QuoteLine("Call-out: truck, crew, packing", 20_000),
                new QuoteLine("Rooms: 3 x 15000", 45_000),
                new QuoteLine("Distance: 1 km after 5 x 400", 400),
                new QuoteLine("Stairs, no elevator: 3 floors x 3 rooms x 1500", 13_500)), lines);
    }

    @Test
    void anElevatorRemovesTheStairsLine() {
        assertEquals(2, calculator.quote(3, 5, 12, true).lines().size());
        assertEquals(3, calculator.quote(3, 5, 12, false).lines().size());
    }

    /** 20 % of 65 400 is 13 080: the deposit is rounded up to whole hundreds, never down. */
    @Test
    void depositIsRoundedUpToHundreds() {
        assertEquals(13_100, calculator.deposit(65_400));
        assertEquals(13_000, calculator.deposit(65_000));
        assertEquals(100, calculator.deposit(1));
        assertEquals(0, calculator.deposit(0));
    }

    @ParameterizedTest(name = "rooms={0} km={1} floor={2} is outside the ranges")
    @CsvSource({"0, 5, 1", "11, 5, 1", "2, -1, 1", "2, 2001, 1", "2, 5, 0", "2, 5, 41"})
    void outOfRangeIsRejected(int rooms, int km, int floor) {
        assertThrows(IllegalArgumentException.class, () -> calculator.quote(rooms, km, floor, true));
    }

    @Test
    void aTariffWithANegativeAmountDoesNotExist() {
        assertThrows(IllegalArgumentException.class, () -> new Tariff(-1, 15_000, 5, 400, 1_500, 20));
        assertThrows(IllegalArgumentException.class, () -> new Tariff(20_000, 15_000, 5, 400, 1_500, 101));
    }
}
