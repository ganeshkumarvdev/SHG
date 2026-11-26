package org.shg.reports.service;

import java.time.ZoneId;
import java.util.*;
import java.security.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.authorization.service.ReportAccessGuard;
import org.shg.reports.api.OperationalReportController.*;
import org.shg.reports.domain.ReportCsv;
import org.shg.reports.repository.OperationalReportRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class OperationalReportService {
    private final DataAccessGuard access;
    private final ReportAccessGuard permissions;
    private final OperationalReportRepository records;
    private final AuditWriter audit;
    private final String zone;
    public OperationalReportService(DataAccessGuard access,ReportAccessGuard permissions,OperationalReportRepository records,AuditWriter audit,
            @Value("${shg.business-zone:Asia/Kolkata}") String zone) { this.access=access;this.permissions=permissions;this.records=records;this.audit=audit;this.zone=ZoneId.of(zone).getId(); }
    private Context authorize(Filters filters,boolean export) {
        // Shared authorization lock prevents revocation and financial changes while reading/exporting.
        var context=access.current(false);permissions.require(context,"REPORT_VIEW");if(export) { permissions.require(context,"REPORT_EXPORT"); }
        if((filters.from()!=null && (filters.from().getYear()<1 || filters.from().getYear()>9999 || filters.from().isAfter(context.today())))
                || (filters.to()!=null && (filters.to().getYear()<1 || filters.to().getYear()>9999 || filters.to().isAfter(context.today())))
                || (filters.from()!=null && filters.to()!=null && filters.from().isAfter(filters.to()))) { throw new IllegalArgumentException("Use a valid historical/current date range."); }
        return context;
    }
    public Summary summary(Filters filters) { return records.summary(authorize(filters,false),filters,zone); }
    public PageResponse<LoanRow> loans(Filters filters,int page,int size) { return records.loans(authorize(filters,false),filters,false,zone,page,size); }
    public PageResponse<PaymentRow> payments(Filters filters,PaymentState status,int page,int size) { return records.payments(authorize(filters,false),filters,status,false,zone,page,size); }
    private void size(long count) { if(count>5000) { throw new ApiException(413,"REPORT_EXPORT_TOO_LARGE","Narrow the report to at most 5000 rows before exporting."); } }
    public byte[] exportLoans(ExportBody body) {
        var context=authorize(body.filters(),true);if(body.paymentStatus()!=null) { throw new IllegalArgumentException("Payment status applies only to payment reports."); }
        var page=records.loans(context,body.filters(),true,zone,0,5001);size(page.totalElements());
        var csv=new StringBuilder("\uFEFF");
        ReportCsv.row(csv,List.of("loan_id","group_id","group_code","group_name","village_id","group_status","loan_status","bank_name","registered_date","approved_schedule",
                "sanctioned_amount","disbursed_amount","scheduled_total","applied_total","scheduled_unpaid_total","overdue_scheduled_total","next_unpaid_due_date","gross_posted_receipt_total",
                "reversed_receipt_total","net_posted_receipt_total","as_of_date","balance_basis","bank_balance_certified"));
        for(var row:page.items()) { ReportCsv.row(csv,Arrays.asList(row.loanId(),row.groupId(),row.groupCode(),row.groupName(),row.villageId(),row.groupStatus(),row.loanStatus(),row.bankName(),row.registeredDate(),row.approvedSchedule(),
                row.sanctionedAmount(),row.disbursedAmount(),row.scheduledTotal(),row.appliedTotal(),row.scheduledUnpaidTotal(),row.overdueScheduledTotal(),row.nextUnpaidDueDate(),row.grossPostedReceiptTotal(),row.reversedReceiptTotal(),row.netPostedReceiptTotal(),
                row.asOfDate(),row.balanceBasis(),row.bankBalanceCertified())); }
        return exported(context,"LOANS",body.reason(),page.items().size(),ReportCsv.bytes(csv));
    }
    public byte[] exportPayments(ExportBody body) {
        var context=authorize(body.filters(),true);var page=records.payments(context,body.filters(),body.paymentStatus(),true,zone,0,5001);size(page.totalElements());
        var csv=new StringBuilder("\uFEFF");
        ReportCsv.row(csv,List.of("submission_id","loan_id","group_id","group_code","group_name","payment_date","submitted_amount","status","current_submission","currently_effective_posted","as_of_date"));
        for(var row:page.items()) { ReportCsv.row(csv,Arrays.asList(row.submissionId(),row.loanId(),row.groupId(),row.groupCode(),row.groupName(),row.paymentDate(),row.submittedAmount(),row.status(),row.currentSubmission(),row.currentlyEffectivePosted(),row.asOfDate())); }
        return exported(context,"PAYMENTS",body.reason(),page.items().size(),ReportCsv.bytes(csv));
    }
    private byte[] exported(Context context,String kind,String reason,int rows,byte[] bytes) {
        try {
            String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            audit.appendChange(context.actor().userId(),"REPORT_EXPORTED","REPORT",UUID.randomUUID(),reason,Map.of("kind",kind,"rows",rows,"sha256",hash,"asOfDate",context.today().toString()));
            return bytes;
        } catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
