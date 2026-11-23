package org.shg.reconciliation;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.shg.reconciliation.domain.BankStatementCsv;
import org.shg.shared.error.ApiException;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;

class BankStatementCsvTest {
    private final BankStatementCsv parser=new BankStatementCsv();
    private static final String ROW="BANK-1,2026-01-02,2026-01-01,PAYMENT,10.20,INR,";
    private BankStatementCsv.Parsed parse(String content) { return parser.parse(new MockMultipartFile("file","loan.csv","text/csv",content.getBytes(StandardCharsets.UTF_8))); }
    @Test void supportsBomCrLfQuotedCommasEscapedQuotesAndMultilineReference() {
        String source="\uFEFF"+BankStatementCsv.HEADER+"\r\n"+ROW+"\"Bank, \"\"receipt\"\"\nreference\"\r\n";
        var parsed=parse(source);assertEquals(1,parsed.rows().size());assertEquals("10.20",parsed.rows().get(0).amount().text());
        assertEquals("Bank, \"receipt\"\nreference",parsed.rows().get(0).reference());assertArrayEquals(source.getBytes(StandardCharsets.UTF_8),parsed.bytes());assertEquals(64,parsed.hash().length());
    }
    @Test void rejectsMalformedQuotesAndWrongHeaderOrColumnCount() {
        for(String content:new String[]{"unknown\n"+ROW,"\n",BankStatementCsv.HEADER+"\n"+ROW+"\"unterminated",BankStatementCsv.HEADER+"\n"+ROW+"\"done\"junk",BankStatementCsv.HEADER+"\n"+ROW+"extra,field"}) {
            assertThrows(ApiException.class,()->parse(content));
        }
    }
    @Test void rejectsAmbiguousDatesCurrencyDirectionAndMoney() {
        for(String row:new String[]{ROW.replace("2026-01-02","01/02/2026"),ROW.replace("2026-01-02","0000-01-02"),ROW.replace("INR","USD"),ROW.replace("PAYMENT","DEBIT"),
                ROW.replace("10.20","-10.20"),ROW.replace("10.20","0.00"),ROW.replace("10.20","1e2"),ROW.replace("10.20","10.201"),ROW.replace("BANK-1"," BANK-1")}) {
            assertThrows(ApiException.class,()->parse(BankStatementCsv.HEADER+"\n"+row));
        }
    }
    @Test void rejectsDuplicateTransactionIdentitiesWithinOneFile() { assertThrows(ApiException.class,()->parse(BankStatementCsv.HEADER+"\n"+ROW+"\n"+ROW)); }
    @Test void rejectsInvalidUtf8AndUnsupportedFileType() {
        assertThrows(ApiException.class,()->parser.parse(new MockMultipartFile("file","loan.csv","text/csv",new byte[]{(byte)0xc3,0x28})));
        assertThrows(ApiException.class,()->parser.parse(new MockMultipartFile("file","loan.xlsx","application/octet-stream",ROW.getBytes(StandardCharsets.UTF_8))));
    }
    @Test void boundsFilesRecordsAndFields() {
        assertEquals(413,assertThrows(ApiException.class,()->parser.parse(new MockMultipartFile("file","loan.csv","text/csv",new byte[BankStatementCsv.MAX_BYTES+1]))).status());
        var content=new StringBuilder(BankStatementCsv.HEADER+"\n");for(int i=0;i<2001;i++) { content.append(ROW.replace("BANK-1","BANK-"+i)).append('\n'); }
        assertThrows(ApiException.class,()->parse(content.toString()));assertThrows(ApiException.class,()->parse(BankStatementCsv.HEADER+"\n"+ROW+"x".repeat(513)));
    }
    @Test void preservesReferenceTextWithoutExecutingOrNormalizingIt() {
        var parsed=parse(BankStatementCsv.HEADER+"\n"+ROW+"=1+1\n");assertEquals("=1+1",parsed.rows().get(0).reference());
        assertNull(parse(BankStatementCsv.HEADER+"\n"+ROW).rows().get(0).reference());
    }
}
