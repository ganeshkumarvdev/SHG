package org.shg.reversals.service;

import java.util.*;
import org.shg.attachments.contract.PrivateEvidenceFiles;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.contract.PaymentReversalDirectory;
import org.shg.reversals.api.ReversalEvidenceController.File;
import org.shg.reversals.api.ReversalEvidenceController.Uploaded;
import org.shg.reversals.repository.ReversalEvidenceRepository;
import org.shg.reversals.repository.ReversalRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service @Transactional
public class ReversalEvidenceTransactions {
    public record Download(File metadata,byte[] bytes) { }
    public record Pin(UUID id,String hash) { }
    private record Fingerprint(int revision,String name,String type,int size,String hash,String reason) { }
    private final DataAccessGuard access;
    private final ReversalAccess authority;
    private final ReversalRepository requests;
    private final PaymentReversalDirectory ledger;
    private final ReversalEvidenceRepository evidence;
    private final PrivateEvidenceFiles files;
    private final AuditWriter audit;
    private final IdempotencyStore idempotency;
    public ReversalEvidenceTransactions(DataAccessGuard access,ReversalAccess authority,ReversalRepository requests,PaymentReversalDirectory ledger,
            ReversalEvidenceRepository evidence,PrivateEvidenceFiles files,AuditWriter audit,IdempotencyStore idempotency) {
        this.access=access;this.authority=authority;this.requests=requests;this.ledger=ledger;this.evidence=evidence;this.files=files;this.audit=audit;this.idempotency=idempotency;
    }
    public Uploaded upload(UUID submission,UUID request,int revision,String key,String reason,MultipartFile part) {
        var context=access.current(true);authority.owner(context,submission,request);var file=files.validate(part);String operation="REVERSAL_EVIDENCE:"+request;
        var fingerprint=new Fingerprint(revision,file.name(),file.mediaType(),file.bytes().length,file.hash(),reason);
        var replay=idempotency.replay(context.actor().userId(),operation,key,fingerprint,Uploaded.class);if(replay.isPresent()) { return replay.get(); }
        ledger.lockAvailable(context,submission);requests.requirePending(context,submission,request,revision);
        if(evidence.count(context,request)>=10) { throw new ApiException(409,"EVIDENCE_LIMIT","This reversal request has reached its ten-file limit."); }
        UUID id=UUID.randomUUID();files.writeInTransaction(id,file.bytes());evidence.insert(context,request,id,file);var result=new Uploaded(id,request,"QUARANTINED");
        audit.appendChange(context.actor().userId(),"REVERSAL_EVIDENCE_UPLOADED","PAYMENT_REVERSAL_REQUEST",request,reason,Map.of("evidenceId",id,"sha256",file.hash(),"byteSize",file.bytes().length));
        idempotency.complete(context.actor().userId(),operation,key,fingerprint,result);return result;
    }
    public File forScan(UUID submission,UUID request,UUID id) {
        var context=access.current(false);var owner=authority.owner(context,submission,request);requests.requirePending(context,submission,request,owner.revision());return evidence.get(context,request,id);
    }
    public File recordScan(UUID submission,UUID request,UUID id,String hash,String verdict) {
        var context=access.current(true);var owner=authority.owner(context,submission,request);ledger.lockAvailable(context,submission);requests.requirePending(context,submission,request,owner.revision());
        var file=evidence.get(context,request,id);if(!file.sha256().equals(hash)) { throw ApiException.conflict(); }files.read(id,file.byteSize(),hash);
        if(evidence.scan(context,file,verdict)) { audit.appendChange(context.actor().userId(),"REVERSAL_EVIDENCE_SCANNED","PAYMENT_REVERSAL_REQUEST",request,"Security scanner completed",Map.of("evidenceId",id,"sha256",hash,"verdict",verdict)); }
        return evidence.get(context,request,id);
    }
    public PageResponse<File> list(UUID submission,UUID request,int page,int size) {
        var context=access.current(false);authority.read(context,submission);requests.get(context,submission,request);return evidence.list(context,request,page,size);
    }
    public Download download(UUID submission,UUID request,UUID id) {
        var context=access.current(false);authority.read(context,submission);requests.get(context,submission,request);var file=evidence.get(context,request,id);
        if(!"CLEAN".equals(file.status())) { throw new ApiException(409,"EVIDENCE_QUARANTINED","Supporting evidence requires successful security clearance before download."); }
        return new Download(file,files.read(id,file.byteSize(),file.sha256()));
    }
    public List<Pin> select(Context context,UUID submission,UUID request,List<UUID> ids) {
        authority.read(context,submission);requests.get(context,submission,request);
        if(ids.isEmpty() || ids.size()>10 || new HashSet<>(ids).size()!=ids.size()) { throw new IllegalArgumentException("Select one to ten distinct supporting evidence files"); }
        return ids.stream().map(id->{var file=evidence.get(context,request,id);
            if(!"CLEAN".equals(file.status())) { throw new ApiException(409,"REVERSAL_PROOF_REQUIRED","Reversal support must pass its security scan."); }
            files.read(id,file.byteSize(),file.sha256());return new Pin(id,file.sha256());}).toList();
    }
}
