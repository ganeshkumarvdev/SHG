package org.shg.reversals.api;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import jakarta.validation.constraints.*;
import org.shg.reversals.service.ReversalEvidenceService;
import org.shg.reversals.service.ReversalEvidenceTransactions;
import org.shg.shared.api.PageResponse;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController @RequestMapping("/api/v1/repayment-submissions/{submission}/reversal-requests/{request}/evidence")
public class ReversalEvidenceController {
    public record File(UUID id,UUID requestId,String originalName,String mediaType,long byteSize,String sha256,String status,UUID uploadedBy,Instant uploadedAt) { }
    public record Uploaded(UUID id,UUID requestId,String status) { }
    private final ReversalEvidenceTransactions transactions;
    private final ReversalEvidenceService scanner;
    public ReversalEvidenceController(ReversalEvidenceTransactions transactions,ReversalEvidenceService scanner) { this.transactions=transactions;this.scanner=scanner; }
    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) ResponseEntity<Uploaded> upload(@PathVariable UUID submission,@PathVariable UUID request,
            @RequestHeader("Idempotency-Key") String key,@RequestParam @Min(1) int expectedRequestRevision,
            @RequestParam @NotBlank @Size(max=1000) String reason,@RequestPart("file") MultipartFile file) {
        return ResponseEntity.accepted().body(transactions.upload(submission,request,expectedRequestRevision,key,reason,file));
    }
    @GetMapping PageResponse<File> list(@PathVariable UUID submission,@PathVariable UUID request,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return transactions.list(submission,request,page,size); }
    @PostMapping("/{id}/security-scan") File scan(@PathVariable UUID submission,@PathVariable UUID request,@PathVariable UUID id) { return scanner.scan(submission,request,id); }
    @GetMapping("/{id}/content") ResponseEntity<byte[]> download(@PathVariable UUID submission,@PathVariable UUID request,@PathVariable UUID id) {
        var result=transactions.download(submission,request,id);var file=result.metadata();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(file.mediaType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.originalName(),StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options","nosniff").contentLength(file.byteSize()).body(result.bytes());
    }
}
