package org.shg.loans.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import jakarta.validation.constraints.*;
import org.shg.shared.financial.MoneyAmount;

/** Bank supplied facts. Rate metadata never drives a calculation. */
public record BankTerms(@NotNull LocalDate effectiveFrom, @NotNull MoneyAmount sanctionedAmount,
        @NotNull MoneyAmount disbursedAmount, @NotNull LocalDate sanctionDate, LocalDate disbursementDate,
        @Size(max=100) String accountReference, @NotBlank @Size(max=150) String tenure,
        @NotBlank @Size(max=60) String frequency, MoneyAmount installmentAmount,
        @Pattern(regexp="-?[0-9]{1,4}(\\.[0-9]{1,8})?") String interestRatePercent,
        @Size(max=60) String interestRateBasis, @Size(max=150) String interestMethod,
        LocalDate firstDueDate, LocalDate finalDueDate, @NotBlank @Size(max=200) String sourceReference) {
    public void validateFacts() {
        if (sanctionedAmount == null || sanctionedAmount.value().signum() <= 0 || disbursedAmount == null
                || (disbursedAmount.value().signum() > 0 && disbursementDate == null)
                || (interestRatePercent != null && (interestRateBasis == null || interestRateBasis.isBlank()))
                || (firstDueDate != null && finalDueDate != null && finalDueDate.isBefore(firstDueDate))) {
            throw new IllegalArgumentException("Inconsistent bank facts");
        }
    }
    public BigDecimal rate() { return interestRatePercent == null ? null : new BigDecimal(interestRatePercent); }
    public BankTerms withoutAccountReference() {
        return new BankTerms(effectiveFrom, sanctionedAmount, disbursedAmount, sanctionDate, disbursementDate,
                null, tenure, frequency, installmentAmount, interestRatePercent, interestRateBasis, interestMethod,
                firstDueDate, finalDueDate, sourceReference);
    }
}
