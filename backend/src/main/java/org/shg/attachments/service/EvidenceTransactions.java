package org.shg.attachments.service;

import java.util.Map;
import java.util.UUID;
import org.shg.attachments.api.EvidenceResponse;
import org.shg.attachments.api.EvidenceResponse.*;
import org.shg.attachments.repository.EvidenceRepository;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.repayments.contract.RepaymentEvidenceDirectory;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service @Transactional
public class EvidenceTransactions {
    public record Download(EvidenceResponse metadata,byte[] bytes) { }
    private record Fingerprint(long expectedVersion,String name,String type,int size,String hash,String reason) { }
    private final DataAccessGuard access;
    private final RepaymentEvidenceDirectory drafts;
    private final EvidenceRepository evidence;
    private final EvidenceFileStore files;
    private final AuditWriter audit;
    private final IdempotencyStore idempotency;
    public EvidenceTransactions(DataAccessGuard access,RepaymentEvidenceDirectory drafts,EvidenceRepository evidence,
                                EvidenceFileStore files,AuditWriter audit,IdempotencyStore idempotency) {
        this.access=access; this.drafts=drafts; this.evidence=evidence; this.files=files; this.audit=audit; this.idempotency=idempotency;
    }
    public Uploaded upload(UUID draft,long version,String key,String reason,MultipartFile part) {
        var context=access.current(true); drafts.own(context,draft); var file=files.validate(part);
        String operation="PAYMENT_EVIDENCE:"+draft;
        var fingerprint=new Fingerprint(version,file.name(),file.mediaType(),file.bytes().length,file.hash(),reason);
        var replay=idempotency.replay(context.actor().userId(),operation,key,fingerprint,Uploaded.class);
        if(replay.isPresent()) { return replay.get(); }
        var target=drafts.lockUpload(context,draft,version);
        if(evidence.count(context,draft,target.revisionId(),false)>=10) { throw new ApiException(409,"EVIDENCE_LIMIT","This revision has reached its ten-file upload limit."); }
        UUID id=UUID.randomUUID(); files.write(id,file.bytes());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if(status==STATUS_ROLLED_BACK) { files.remove(id); }
                else if(status!=STATUS_COMMITTED) {
                    org.slf4j.LoggerFactory.getLogger(EvidenceTransactions.class).warn("Evidence commit outcome uncertain; retained evidenceId={}",id);
                }
            }
        });
        evidence.insert(context,draft,target.revisionId(),id,file);
        audit.appendChange(context.actor().userId(),"PAYMENT_EVIDENCE_UPLOADED","PAYMENT_EVIDENCE",id,reason,
                Map.of("draftId",draft,"revisionId",target.revisionId(),"sha256",file.hash(),"byteSize",file.bytes().length));
        var result=new Uploaded(id,draft,target.revisionId(),"QUARANTINED");
        idempotency.complete(context.actor().userId(),operation,key,fingerprint,result); return result;
    }
    public PageResponse<EvidenceResponse> list(UUID draft,int page,int size) {
        var context=access.current(false); drafts.read(context,draft); return evidence.list(context,draft,page,size);
    }
    public EvidenceResponse forScan(UUID draft,UUID id) {
        var context=access.current(false); drafts.own(context,draft); return evidence.get(context,draft,id);
    }
    public EvidenceResponse recordScan(UUID draft,UUID id,String hash,String verdict) {
        var context=access.current(true); drafts.own(context,draft); var file=evidence.get(context,draft,id);
        if(!file.sha256().equals(hash)) { throw ApiException.conflict(); }
        if(evidence.scanned(context,id,hash,verdict)) {
            audit.appendChange(context.actor().userId(),"PAYMENT_EVIDENCE_SCANNED","PAYMENT_EVIDENCE",id,"Security scanner completed",
                    Map.of("draftId",draft,"sha256",hash,"verdict",verdict));
        }
        return evidence.get(context,draft,id);
    }
    public Download download(UUID draft,UUID id) {
        var context=access.current(false); drafts.read(context,draft); var file=evidence.get(context,draft,id);
        if(!file.status().equals("CLEAN")) { throw new ApiException(409,"EVIDENCE_QUARANTINED","Evidence cannot be downloaded before successful security clearance."); }
        byte[] bytes=files.read(id,file.byteSize(),file.sha256());
        audit.appendChange(context.actor().userId(),"PAYMENT_EVIDENCE_DOWNLOADED","PAYMENT_EVIDENCE",id,"Authorized evidence download",Map.of("draftId",draft,"revisionId",file.revisionId()));
        return new Download(file,bytes);
    }
    public Requirement requirement(UUID draft) {
        var context=access.current(false); var target=drafts.read(context,draft);
        long count=evidence.count(context,draft,target.revisionId(),true);
        if(count>0) { var file=evidence.firstClean(context,draft,target.revisionId()); files.read(file.id(),file.byteSize(),file.sha256()); }
        return new Requirement(true,target.revisionId(),count,count>0);
    }
}
