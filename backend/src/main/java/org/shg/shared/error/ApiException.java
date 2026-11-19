package org.shg.shared.error;

public class ApiException extends RuntimeException {
    private final int status;
    private final String code;

    public ApiException(int status, String code, String safeMessage) {
        super(safeMessage);
        this.status = status;
        this.code = code;
    }

    public int status() { return status; }
    public String code() { return code; }
    public static ApiException denied() {
        return new ApiException(403, "ACCESS_DENIED", "The operation is not permitted.");
    }
    public static ApiException missing() {
        return new ApiException(404, "NOT_FOUND", "The requested record was not found.");
    }
    public static ApiException conflict() {
        return new ApiException(409, "STATE_CONFLICT", "The record changed or the operation conflicts with existing data.");
    }
}
