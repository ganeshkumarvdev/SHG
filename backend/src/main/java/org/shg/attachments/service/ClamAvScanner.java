package org.shg.attachments.service;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.shg.shared.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Only a configured private scanner can produce a clearance; no client-supplied verdict. */
@Component
public class ClamAvScanner {
    private static final java.util.concurrent.ScheduledThreadPoolExecutor DEADLINES=new java.util.concurrent.ScheduledThreadPoolExecutor(1,task -> {
        var thread=new Thread(task,"evidence-scan-deadline"); thread.setDaemon(true); return thread;
    });
    static { DEADLINES.setRemoveOnCancelPolicy(true); }
    private final String host;
    private final int port;
    public ClamAvScanner(@Value("${shg.evidence.scanner-host:}") String host,@Value("${shg.evidence.scanner-port:3310}") int port) { this.host=host; this.port=port; }
    public String scan(byte[] bytes) {
        if(host.isBlank()) { throw unavailable(); }
        try(var socket=new Socket()) {
            var deadline=DEADLINES.schedule(() -> { try { socket.close(); } catch(IOException ignored) { } },15,java.util.concurrent.TimeUnit.SECONDS);
            try {
            socket.connect(new InetSocketAddress(host,port),2000); socket.setSoTimeout(10000);
            var output=new DataOutputStream(socket.getOutputStream()); output.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
            for(int offset=0;offset<bytes.length;offset+=8192) { int size=Math.min(8192,bytes.length-offset); output.writeInt(size); output.write(bytes,offset,size); }
            output.writeInt(0); output.flush(); var input=socket.getInputStream(); var reply=new ByteArrayOutputStream();
            for(int i=0;i<1024;i++) { int value=input.read(); if(value<0 || value==0) { break; } reply.write(value); }
            String verdict=reply.toString(StandardCharsets.US_ASCII).strip();
            if(verdict.equals("stream: OK")) { return "CLEAN"; }
            if(verdict.startsWith("stream: ") && verdict.endsWith(" FOUND")) { return "REJECTED"; }
            throw unavailable();
            } finally { deadline.cancel(false); }
        } catch(IOException failed) { throw unavailable(); }
    }
    private static ApiException unavailable() { return new ApiException(503,"EVIDENCE_SCAN_UNAVAILABLE","Evidence remains quarantined until the security scan succeeds."); }
}
