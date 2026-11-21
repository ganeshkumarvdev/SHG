package org.shg.repayments.domain;

import java.time.LocalDate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.shg.shared.financial.MoneyAmount;

/** Unverified intake facts, never an allocation, approval or ledger entry. */
public record RepaymentFacts(@NotNull LocalDate paymentDate, @NotNull MoneyAmount amount,
        @NotBlank @Size(max=60) String paymentMode, @Size(max=200) String bankReference,
        @Size(max=200) String receiptNumber, @Size(max=1000) String remarks) {
    public void validateAmount() {
        if (amount == null || amount.value().signum() <= 0) { throw new IllegalArgumentException("A positive payment amount is required"); }
    }
    @Override public String toString() { return "RepaymentFacts[redacted]"; }
}
