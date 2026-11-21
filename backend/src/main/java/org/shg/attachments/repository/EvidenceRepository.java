package org.shg.attachments.repository;

import java.util.UUID;
import org.shg.attachments.api.EvidenceResponse;
import org.shg.attachments.service.EvidenceFileStore.Validated;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class EvidenceRepository {
    private static final String FROM=" FROM repayment_evidence_files f LEFT JOIN repayment_evidence_scan_results s ON s.evidence_id=f.id";
    private static final String SELECT="SELECT f.*,coalesce(s.verdict,'QUARANTINED') AS status,s.scanned_at";
    private final NamedParameterJdbcTemplate jdbc;
    public EvidenceRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static EvidenceResponse row(java.sql.ResultSet rs) throws java.sql.SQLException {
        var scanned=rs.getTimestamp("scanned_at");
        return new EvidenceResponse(rs.getObject("id",UUID.class),rs.getObject("revision_id",UUID.class),rs.getString("original_name"),
                rs.getString("media_type"),rs.getLong("byte_size"),rs.getString("sha256"),rs.getString("status"),rs.getObject("created_by",UUID.class),
                rs.getTimestamp("created_at").toInstant(),scanned==null?null:scanned.toInstant());
    }
    public EvidenceResponse get(Context context,UUID draft,UUID id) {
        return jdbc.query(SELECT+FROM+" WHERE f.draft_id=:draft AND f.id=:id",context.parameters().addValue("draft",draft).addValue("id",id),
                (rs,n)->row(rs)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<EvidenceResponse> list(Context context,UUID draft,int page,int size) {
        var params=context.parameters().addValue("draft",draft).addValue("size",size).addValue("offset",(long)page*size);
        return new PageResponse<>(jdbc.query(SELECT+FROM+" WHERE f.draft_id=:draft ORDER BY f.created_at DESC,f.id LIMIT :size OFFSET :offset",params,
                (rs,n)->row(rs)),page,size,jdbc.queryForObject("SELECT count(*) FROM repayment_evidence_files WHERE draft_id=:draft",params,Long.class));
    }
    public long count(Context context,UUID draft,UUID revision,boolean clean) {
        return jdbc.queryForObject("SELECT count(*)"+FROM+" WHERE f.draft_id=:draft AND f.revision_id=:revision"+(clean?" AND s.verdict='CLEAN'":""),
                context.parameters().addValue("draft",draft).addValue("revision",revision),Long.class);
    }
    public EvidenceResponse firstClean(Context context,UUID draft,UUID revision) {
        return jdbc.query(SELECT+FROM+" WHERE f.draft_id=:draft AND f.revision_id=:revision AND s.verdict='CLEAN' ORDER BY f.created_at,f.id LIMIT 1",
                context.parameters().addValue("draft",draft).addValue("revision",revision),(rs,n)->row(rs)).stream().findFirst()
                .orElseThrow(()->new ApiException(409,"PAYMENT_PROOF_REQUIRED","Attach and security-scan payment proof for the current revision."));
    }
    public void insert(Context context,UUID draft,UUID revision,UUID id,Validated file) {
        jdbc.update("""
                INSERT INTO repayment_evidence_files(id,draft_id,revision_id,original_name,media_type,byte_size,sha256,created_by,created_at)
                VALUES (:id,:draft,:revision,:name,:type,:size,:hash,:actorId,:now)
                """,context.parameters().addValue("id",id).addValue("draft",draft).addValue("revision",revision).addValue("name",file.name())
                .addValue("type",file.mediaType()).addValue("size",file.bytes().length).addValue("hash",file.hash()));
    }
    public boolean scanned(Context context,UUID evidence,String hash,String verdict) {
        return jdbc.update("""
                INSERT INTO repayment_evidence_scan_results(id,evidence_id,sha256,verdict,scanner,requested_by,scanned_at)
                VALUES (:id,:evidence,:hash,:verdict,'CLAMAV_INSTREAM',:actorId,:now) ON CONFLICT(evidence_id) DO NOTHING
                """,context.parameters().addValue("id",UUID.randomUUID()).addValue("evidence",evidence).addValue("hash",hash).addValue("verdict",verdict))==1;
    }
}
