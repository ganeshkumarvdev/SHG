package org.shg.reconciliation.domain;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.time.LocalDate;
import java.util.*;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** Versioned application exchange format, not a guess at a lender's native export. */
@Component
public class BankStatementCsv {
    public static final String SCHEMA="LOAN_PAYMENTS_CSV_V1";
    public static final String HEADER="transaction_id,booking_date,value_date,kind,amount,currency,reference";
    public static final int MAX_BYTES=2*1024*1024,MAX_ROWS=2000;
    public record Row(int number,String transactionId,LocalDate bookingDate,LocalDate valueDate,String kind,MoneyAmount amount,String currency,String reference) { }
    public record Parsed(String name,byte[] bytes,String hash,List<Row> rows) { }
    public Parsed parse(MultipartFile part) {
        String name=part.getOriginalFilename();
        if(name==null || name.isBlank() || name.length()>200 || name.contains("/") || name.contains("\\") || name.chars().anyMatch(Character::isISOControl)
                || !name.toLowerCase(Locale.ROOT).endsWith(".csv") || !Set.of("text/csv","application/csv","text/plain").contains(Objects.toString(part.getContentType(),""))) {
            throw new ApiException(415,"BANK_CSV_TYPE","Use a UTF-8 CSV file in the application loan-payment template.");
        }
        if(part.getSize()>MAX_BYTES) { throw size(); }
        try(var input=part.getInputStream()) {
            byte[] bytes=input.readNBytes(MAX_BYTES+1);if(bytes.length==0 || bytes.length>MAX_BYTES) { throw size(); }
            String data=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            if(data.startsWith("\uFEFF")) { data=data.substring(1); }
            var records=records(data);if(records.isEmpty() || !records.get(0).equals(List.of(HEADER.split(",")))) { throw invalid("Use the exact template header."); }
            if(records.size()<2 || records.size()>MAX_ROWS+1) { throw invalid("Provide between 1 and 2000 data records."); }
            var rows=new ArrayList<Row>();var ids=new HashSet<String>();
            for(int index=1;index<records.size();index++) {
                var fields=records.get(index);if(fields.size()!=7) { throw invalid("Record "+index+" must contain seven fields."); }
                try {
                    String id=fields.get(0),reference=fields.get(6);
                    if(id.isBlank() || id.length()>120 || !id.equals(id.strip()) || id.chars().anyMatch(Character::isISOControl)
                            || reference.length()>200 || reference.indexOf('\0')>=0 || !ids.add(id)) { throw new IllegalArgumentException(); }
                    LocalDate booking=date(fields.get(1)),value=date(fields.get(2));String kind=fields.get(3);
                    MoneyAmount amount=MoneyAmount.of(fields.get(4));
                    if(!Set.of("PAYMENT","PAYMENT_REVERSAL").contains(kind) || !fields.get(5).equals("INR") || amount.value().signum()<=0) { throw new IllegalArgumentException(); }
                    rows.add(new Row(index,id,booking,value,kind,amount,"INR",reference.isEmpty()?null:reference));
                } catch(IllegalArgumentException | java.time.DateTimeException invalid) { throw invalid("Record "+index+" has invalid or repeated transaction facts; use ISO dates, positive decimal amounts and explicit payment kinds."); }
            }
            return new Parsed(name,bytes,HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),List.copyOf(rows));
        } catch(CharacterCodingException invalid) { throw invalid("CSV must contain valid UTF-8 text."); }
        catch(IOException failure) { throw invalid("CSV could not be read."); }
        catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    private static LocalDate date(String value) { if(!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) { throw new IllegalArgumentException(); }var date=LocalDate.parse(value);if(date.getYear()<1) { throw new IllegalArgumentException(); }return date; }
    private static ApiException size() { return new ApiException(413,"BANK_CSV_SIZE","CSV must be nonempty and no larger than 2 MiB."); }
    private static ApiException invalid(String message) { return new ApiException(400,"BANK_CSV_INVALID",message); }
    private static List<List<String>> records(String data) {
        var records=new ArrayList<List<String>>();var row=new ArrayList<String>();var field=new StringBuilder();boolean quoted=false,closed=false;
        for(int i=0;i<data.length();i++) {
            char c=data.charAt(i);if(c=='\0') { throw invalid("CSV cannot contain NUL characters."); }
            if(quoted) {
                if(c=='"') { if(i+1<data.length() && data.charAt(i+1)=='"') { field.append('"');i++; }else { quoted=false;closed=true; } }
                else { field.append(c); }
            } else if(c==',' || c=='\n' || c=='\r') {
                row.add(field.toString());field.setLength(0);closed=false;
                if(row.size()>7) { throw invalid("Too many CSV fields."); }
                if(c!=',') {
                    if(c=='\r' && i+1<data.length() && data.charAt(i+1)=='\n') { i++; }
                    if(!(row.size()==1 && row.get(0).isEmpty())) { records.add(List.copyOf(row)); }row.clear();
                    if(records.size()>MAX_ROWS+1) { throw invalid("CSV exceeds the data-record limit."); }
                }
            } else if(closed) { throw invalid("Unexpected characters after a quoted field."); }
            else if(c=='"') { if(field.length()!=0) { throw invalid("Quote must begin a CSV field."); }quoted=true; }
            else { field.append(c); }
            if(field.length()>512) { throw invalid("CSV field exceeds its limit."); }
        }
        if(quoted) { throw invalid("CSV contains an unterminated quoted field."); }
        if(field.length()>0 || !row.isEmpty() || closed) { row.add(field.toString());records.add(List.copyOf(row)); }
        return records;
    }
}
