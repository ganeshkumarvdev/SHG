package org.shg.roles.contract;

import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ReminderRecipientDirectory {
    private final NamedParameterJdbcTemplate jdbc;
    public ReminderRecipientDirectory(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public void require(Context context,UUID loan,UUID recipient) {
        var parameters=context.parameters().addValue("actorId",recipient).addValue("loan",loan)
                .addValue("loanPermission","LOAN_VIEW").addValue("paymentPermission","REPAYMENT_VIEW");
        Boolean valid=jdbc.queryForObject(ScopeSql.TREE+"SELECT EXISTS(SELECT 1 FROM shg_loans l JOIN shg_groups g ON g.id=l.group_id JOIN users u ON u.id=:actorId AND u.active AND NOT u.must_change_password WHERE l.id=:loan AND "
                +ScopeSql.group("g","loanPermission")+" AND "+ScopeSql.group("g","paymentPermission")+")",parameters,Boolean.class);
        if(!Boolean.TRUE.equals(valid)) { throw new ApiException(409,"REMINDER_RECIPIENT_UNAVAILABLE","Select an active recipient with current loan and repayment access for this group."); }
    }
}
