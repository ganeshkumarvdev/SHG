package org.shg.loans.api;

import java.time.LocalDate;
import java.util.UUID;
import org.shg.loans.domain.BankTerms;

public record LoanResponse(UUID id, UUID groupId, UUID branchId, String registrationReference,
        String currency, String status, long version, TermResponse latestTerms, UUID effectiveTermsVersionId,
        UUID latestScheduleVersionId, LocalDate asOfDate) {
    public record TermResponse(UUID id, int revision, BankTerms facts, boolean accountReferenceVisible,
                               String maskedAccountReference) { }
    public record Captured(UUID loanId, UUID versionId, int revision, long loanVersion) { }
}
