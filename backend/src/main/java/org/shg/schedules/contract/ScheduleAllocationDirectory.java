package org.shg.schedules.contract;

import java.time.LocalDate;
import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Original approved schedule facts, never an outstanding-balance projection. */
@Service @Transactional(propagation=Propagation.MANDATORY)
public class ScheduleAllocationDirectory {
    public record Installment(UUID id,int installmentNumber,LocalDate dueDate,MoneyAmount scheduledTotal) { }
    private final NamedParameterJdbcTemplate jdbc;
    public ScheduleAllocationDirectory(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static Installment row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Installment(rs.getObject("id",UUID.class),rs.getInt("installment_number"),rs.getObject("due_date",LocalDate.class),new MoneyAmount(rs.getBigDecimal("total")));
    }
    public Installment require(Context context,UUID loan,UUID schedule,UUID installment) {
        return jdbc.query("SELECT * FROM loan_schedules WHERE loan_id=:loan AND schedule_version_id=:schedule AND id=:id",
                context.parameters().addValue("loan",loan).addValue("schedule",schedule).addValue("id",installment),(rs,n)->row(rs))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<Installment> list(Context context,UUID loan,UUID schedule,int page,int size) {
        var params=context.parameters().addValue("loan",loan).addValue("schedule",schedule).addValue("size",size).addValue("offset",(long)page*size);
        String where=" FROM loan_schedules WHERE loan_id=:loan AND schedule_version_id=:schedule";
        return new PageResponse<>(jdbc.query("SELECT *"+where+" ORDER BY due_date,installment_number LIMIT :size OFFSET :offset",params,(rs,n)->row(rs)),page,size,
                jdbc.queryForObject("SELECT count(*)"+where,params,Long.class));
    }
}
