package org.shg.repayments;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.shg.attachments.api.EvidenceResponse.Uploaded;
import org.shg.attachments.repository.EvidenceRepository;
import org.shg.attachments.service.EvidenceFileStore;
import org.shg.attachments.service.EvidenceTransactions;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.repayments.contract.RepaymentEvidenceDirectory;
import org.shg.shared.idempotency.IdempotencyStore;
import org.shg.shared.security.SessionIdentity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EvidenceCommitOutcomeTest {
    @Test void uncertainDatabaseCommitMustNotDeletePotentiallyReferencedReceipt() {
        var access=mock(DataAccessGuard.class); var drafts=mock(RepaymentEvidenceDirectory.class);
        var repository=mock(EvidenceRepository.class); var files=mock(EvidenceFileStore.class);
        var audit=mock(AuditWriter.class); var retries=mock(IdempotencyStore.class);
        UUID draft=UUID.randomUUID(),revision=UUID.randomUUID(),actor=UUID.randomUUID();
        var context=new DataAccessGuard.Context(new SessionIdentity(actor,"intake-author",0),Instant.now(),LocalDate.of(2026,11,21));
        when(access.current(true)).thenReturn(context);
        when(drafts.lockUpload(context,draft,1)).thenReturn(new RepaymentEvidenceDirectory.Target(draft,revision,1));
        var part=new MockMultipartFile("file","receipt.png","image/png",new byte[]{1});
        when(files.validate(part)).thenReturn(new EvidenceFileStore.Validated("receipt.png","image/png",new byte[]{1},"a".repeat(64)));
        when(retries.replay(any(),anyString(),anyString(),any(),eq(Uploaded.class))).thenReturn(Optional.empty());
        var service=new EvidenceTransactions(access,drafts,repository,files,audit,retries);
        TransactionSynchronizationManager.initSynchronization();
        try {
            var result=service.upload(draft,1,"test-request-key","Attach receipt",part);
            TransactionSynchronizationManager.getSynchronizations().forEach(callback -> callback.afterCompletion(TransactionSynchronization.STATUS_UNKNOWN));
            verify(files).write(eq(result.evidenceId()),any());
            verify(files,never()).remove(any());
        } finally { TransactionSynchronizationManager.clearSynchronization(); }
    }
}
