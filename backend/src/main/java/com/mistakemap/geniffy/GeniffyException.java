package com.mistakemap.geniffy;

public class GeniffyException extends RuntimeException {

    private final int statusCode;
    private final String requestId;

    public GeniffyException(int statusCode, String requestId, String message, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
        this.requestId = requestId;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getRequestId() {
        return requestId;
    }
}
