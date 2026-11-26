package org.shg.reports.domain;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.shg.shared.error.ApiException;

/** RFC-style quoted fields with spreadsheet formula neutralization for every cell. */
public final class ReportCsv {
    private ReportCsv() { }
    public static String cell(Object value) {
        String text=value==null?"":value.toString();int first=0;
        while(first<text.length() && (Character.isWhitespace(text.charAt(first)) || Character.isISOControl(text.charAt(first)) || text.charAt(first)=='\uFEFF')) { first++; }
        if((first<text.length() && "=+-@".indexOf(text.charAt(first))>=0) || (!text.isEmpty() && "\t\r\n".indexOf(text.charAt(0))>=0)) { text="'"+text; }
        return "\""+text.replace("\"","\"\"")+"\"";
    }
    public static void row(StringBuilder output,List<?> fields) {
        for(int i=0;i<fields.size();i++) { if(i>0) { output.append(','); }output.append(cell(fields.get(i))); }output.append("\r\n");
    }
    public static byte[] bytes(StringBuilder output) {
        byte[] bytes=output.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>8*1024*1024) { throw new ApiException(413,"REPORT_EXPORT_TOO_LARGE","Narrow the report filters before exporting."); }return bytes;
    }
}
