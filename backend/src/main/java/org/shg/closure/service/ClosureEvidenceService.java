package org.shg.closure.service;

import java.util.UUID;
import org.shg.attachments.contract.PrivateEvidenceFiles;
import org.shg.closure.api.ClosureEvidenceController.File;
import org.springframework.stereotype.Service;

/** Scanner transport runs outside locks/transactions, followed by fresh authorization. */
@Service
public class ClosureEvidenceService {
    private final ClosureEvidenceTransactions transactions;
    private final PrivateEvidenceFiles files;
    public ClosureEvidenceService(ClosureEvidenceTransactions transactions,PrivateEvidenceFiles files) { this.transactions=transactions;this.files=files; }
    public File scan(UUID loan,UUID request,UUID id) {
        var file=transactions.forScan(loan,request,id);if(!"QUARANTINED".equals(file.status())) { return file; }
        String verdict=files.scan(files.read(id,file.byteSize(),file.sha256()));return transactions.recordScan(loan,request,id,file.sha256(),verdict);
    }
}
