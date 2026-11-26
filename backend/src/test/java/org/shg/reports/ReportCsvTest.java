package org.shg.reports;

import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.shg.reports.domain.ReportCsv;
import static org.junit.jupiter.api.Assertions.*;

class ReportCsvTest {
    @Test void quotesCommasDoubleQuotesAndEmbeddedNewlines() {
        var output=new StringBuilder();ReportCsv.row(output,Arrays.asList("a,b","say \"yes\"","first\nsecond",null));
        assertEquals("\"a,b\",\"say \"\"yes\"\"\",\"first\nsecond\",\"\"\r\n",output.toString());
    }
    @Test void neutralizesFormulaPrefixesAfterWhitespaceAndControlCharacters() {
        for(String source:Arrays.asList("=1+1","+SUM(A1)","-2+3","@SUM(A1)","  =cmd()","\tformula","\nvalue","\uFEFF=1")) {
            assertTrue(ReportCsv.cell(source).startsWith("\"'"),source);
        }
        assertEquals("\"0.30\"",ReportCsv.cell("0.30"));
    }
    @Test void preservesUnicodeAndRejectsOversizedExports() {
        assertEquals("தமிழ்",new String(ReportCsv.bytes(new StringBuilder("தமிழ்")),StandardCharsets.UTF_8));
        assertThrows(org.shg.shared.error.ApiException.class,()->ReportCsv.bytes(new StringBuilder("x".repeat(8*1024*1024+1))));
    }
}
