package org.shg.schedules.domain;

import java.time.LocalDate;
import jakarta.validation.constraints.*;
import org.shg.shared.financial.MoneyAmount;

public record Installment(@Min(1) int installmentNumber, @NotNull LocalDate dueDate,
                          MoneyAmount principal, MoneyAmount interest, MoneyAmount charges, @NotNull MoneyAmount total) {
    public void validateComponents() {
        int known = (principal == null ? 0 : 1) + (interest == null ? 0 : 1) + (charges == null ? 0 : 1);
        if (total == null || (known != 0 && known != 3) || (known == 3
                && total.value().compareTo(principal.value().add(interest.value()).add(charges.value())) != 0)) {
            throw new IllegalArgumentException("Supply all bank components or leave the breakdown unknown");
        }
    }
}
