package org.shg.closure.api;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import jakarta.validation.constraints.*;
import org.shg.closure.service.ClosureEvidenceService;
import org.shg.closure.service.ClosureEvidenceTransactions;
import org.shg.shared.api.PageResponse;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController @RequestMapping("/api/v1/loans/{loan}/closure-requests/{request}/evidence")
public class ClosureEvidenceController {
    public record File(UUID id,UUID requestId,String originalName,String mediaType,long byteSize,String sha256,String status,UUID uploadedBy,Instant uploadedAt) { }
    public record Uploaded(UUID id,UUID requestId,String status) { }
    private final ClosureEvidenceTransactions transactions;
    private final ClosureEvidenceService scanner;
    public ClosureEvidenceController(ClosureEvidenceTransactions transactions,ClosureEvidenceService scanner) { this.transactions=transactions;this.scanner=scanner; }
    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) ResponseEntity<Uploaded> upload(@PathVariable UUID loan,@PathVariable UUID request,
            @RequestHeader("Idempotency-Key") String key,@RequestParam @Min(1) int expectedRequestRevision,
            @RequestParam @NotBlank @Size(max=1000) String reason,@RequestPart("file") MultipartFile file) {
        return ResponseEntity.accepted().body(transactions.upload(loan,request,expectedRequestRevision,key,reason,file));
    }
    @GetMapping PageResponse<File> list(@PathVariable UUID loan,@PathVariable UUID request,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return transactions.list(loan,request,page,size); }
    @PostMapping("/{id}/security-scan") File scan(@PathVariable UUID loan,@PathVariable UUID request,@PathVariable UUID id) { return scanner.scan(loan,request,id); }
    @GetMapping("/{id}/content") ResponseEntity<byte[]> download(@PathVariable UUID loan,@PathVariable UUID request,@PathVariable UUID id) {
        var result=transactions.download(loan,request,id);var file=result.metadata();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(file.mediaType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.originalName(),StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options","nosniff").contentLength(file.byteSize()).body(result.bytes());
    }
}
