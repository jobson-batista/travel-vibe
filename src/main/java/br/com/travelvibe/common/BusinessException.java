package br.com.travelvibe.common;

import org.springframework.http.HttpStatus;

/** Business rule error whose message is safe to show to the user. */
public class BusinessException extends RuntimeException {
    private final HttpStatus status;

    public BusinessException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
