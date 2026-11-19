package org.shg.schedules.service;

import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.loans.api.LoanResponse.Captured;
import org.shg.loans.contract.LoanCaptureDirectory;
import org.shg.schedules.api.ScheduleController.Capture;
import org.shg.schedules.api.ScheduleController.Summary;
import org.shg.schedules.domain.Installment;
import org.shg.schedules.repository.ScheduleRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class ScheduleService {
    private final DataAccessGuard access;
    private final LoanCaptureDirectory loans;
    private final ScheduleRepository schedules;
    private final IdempotencyStore idempotency;
    private final AuditWriter audit;
    public ScheduleService(DataAccessGuard access, LoanCaptureDirectory loans, ScheduleRepository schedules, IdempotencyStore idempotency, AuditWriter audit) {
        this.access = access; this.loans = loans; this.schedules = schedules; this.idempotency = idempotency; this.audit = audit;
    }
    public Captured capture(UUID loan, String key, Capture body) {
        var context = access.current(true); loans.requireCapture(context, loan);
        String operation = "CAPTURE_SCHEDULE:" + loan;
        var replay = idempotency.replay(context.actor().userId(), operation, key, body, Captured.class);
        if (replay.isPresent()) { return replay.get(); }
        loans.lockDraft(loan, body.expectedVersion()); loans.requireOwnTerms(loan, body.termsVersionId());
        var numbers = new HashSet<Integer>();
        for (var row : body.installments()) {
            row.validateComponents(); if (!numbers.add(row.installmentNumber())) { throw new IllegalArgumentException("Repeated installment number"); }
        }
        UUID id = UUID.randomUUID(); int revision = schedules.nextRevision(context, loan);
        schedules.insert(context, loan, id, revision, body);
        var result = new Captured(loan, id, revision, loans.attachSchedule(loan, id));
        audit.appendChange(context.actor().userId(), "LOAN_SCHEDULE_CAPTURED", "LOAN", loan, body.reason(),
                Map.of("scheduleVersionId", id, "termsVersionId", body.termsVersionId(), "revision", revision,
                        "installmentCount", body.installments().size(), "sourceReference", body.sourceReference()));
        idempotency.complete(context.actor().userId(), operation, key, body, result); return result;
    }
    public PageResponse<Summary> list(UUID loan, int page, int size) {
        var context = access.current(false); loans.requireRead(context, loan); return schedules.list(context, loan, page, size);
    }
    public Summary get(UUID loan, UUID id) { var context = access.current(false); loans.requireRead(context, loan); return schedules.get(context, loan, id); }
    public PageResponse<Installment> installments(UUID loan, UUID id, int page, int size) {
        var context = access.current(false); loans.requireRead(context, loan); return schedules.installments(context, loan, id, page, size);
    }
}
