package org.shg.loans.contract;

import java.util.*;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.repository.LoanRepository;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class LoanClosureDirectory {
    public record Snapshot(UUID id,long version,String status,List<String> blockers,String hash,java.time.LocalDate latestActivityDate) { }
    private final LoanRepository loans;
    private final NamedParameterJdbcTemplate jdbc;
    public LoanClosureDirectory(LoanRepository loans,NamedParameterJdbcTemplate jdbc) { this.loans=loans;this.jdbc=jdbc; }
    public void require(Context context,UUID loan,Permission permission) { loans.require(context,loan,permission); }
    public Snapshot snapshot(Context context,UUID loan,boolean lock) {
        return jdbc.query("SELECT id,version,status,loan_closure_blockers(id) AS blockers,loan_closure_fingerprint(id) AS hash,loan_closure_latest_activity(id) AS latest_activity FROM shg_loans WHERE id=:loan"+(lock?" FOR UPDATE":""),
                context.parameters().addValue("loan",loan),(rs,n)->new Snapshot(loan,rs.getLong("version"),rs.getString("status"),List.of((String[])rs.getArray("blockers").getArray()),rs.getString("hash"),rs.getObject("latest_activity",java.time.LocalDate.class)))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
    public void close(Context context,UUID loan,long version) {
        if(jdbc.update("UPDATE shg_loans SET status='CLOSED',version=version+1 WHERE id=:loan AND version=:version AND status IN ('ACTIVE','SETTLED')",
                context.parameters().addValue("loan",loan).addValue("version",version))!=1) { throw ApiException.conflict(); }
    }
}
