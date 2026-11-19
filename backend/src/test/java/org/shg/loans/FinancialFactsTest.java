package org.shg.loans;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.shg.loans.domain.BankTerms;
import org.shg.schedules.domain.Installment;
import org.shg.shared.financial.MoneyAmount;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class FinancialFactsTest {
    final JsonMapper json = JsonMapper.builder().build();
    final LocalDate date = LocalDate.of(2026, 1, 1);
    @Test void exactDecimalStringsRoundTripWithoutBinaryFloatingPoint() {
        var value = json.readValue("\"99999999999999999.99\"", MoneyAmount.class);
        assertEquals(new BigDecimal("99999999999999999.99"), value.value());
        assertEquals("\"99999999999999999.99\"", json.writeValueAsString(value));
        assertEquals("0.30", new MoneyAmount(MoneyAmount.of("0.10").value().add(MoneyAmount.of("0.20").value())).text());
    }
    @Test void invalidOrLossyAmountRepresentationsAreRejected() {
        for (String input : new String[]{"0.1", "1", "-1", "\"-1.00\"", "\"1e2\"", "\"1.001\"", "\"100000000000000000.00\"", "\" 1.00\""}) {
            assertThrows(RuntimeException.class, () -> json.readValue(input, MoneyAmount.class), input);
        }
        assertThrows(IllegalArgumentException.class, () -> new MoneyAmount(new BigDecimal("1.001")));
    }
    @Test void scheduleBreakdownIsUnknownOrCompleteAndExact() {
        assertDoesNotThrow(() -> new Installment(1, date, null, null, null, MoneyAmount.of("12.00")).validateComponents());
        assertDoesNotThrow(() -> new Installment(1, date, MoneyAmount.of("0.10"), MoneyAmount.of("0.20"), MoneyAmount.of("0.00"), MoneyAmount.of("0.30")).validateComponents());
        assertThrows(IllegalArgumentException.class, () -> new Installment(1, date, MoneyAmount.of("1"), null, null, MoneyAmount.of("1")).validateComponents());
        assertThrows(IllegalArgumentException.class, () -> new Installment(1, date, MoneyAmount.of("1"), MoneyAmount.of("2"), MoneyAmount.of("0"), MoneyAmount.of("1")).validateComponents());
    }
    @Test void rateRequiresItsBankSuppliedBasisAndDisbursementRequiresDate() {
        assertThrows(IllegalArgumentException.class, () -> terms("100", null, "12.5", null).validateFacts());
        assertThrows(IllegalArgumentException.class, () -> terms("100", null, null, null).validateFacts());
        assertDoesNotThrow(() -> terms("200", date, "12.5", "PER_ANNUM").validateFacts());
        assertDoesNotThrow(() -> terms("0", null, null, null).validateFacts());
    }
    private BankTerms terms(String disbursed, LocalDate disbursement, String rate, String basis) {
        return new BankTerms(date, MoneyAmount.of("100"), MoneyAmount.of(disbursed), date, disbursement,
                "1234567890", "Bank stated tenure", "Bank stated frequency", null, rate, basis, null, null, null, "Bank letter");
    }
}
