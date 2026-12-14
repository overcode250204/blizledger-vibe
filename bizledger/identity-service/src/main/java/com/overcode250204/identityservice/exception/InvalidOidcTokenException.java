package com.overcode250204.identityservice.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.UNAUTHORIZED)
public class InvalidOidcTokenException extends RuntimeException {
    public InvalidOidcTokenException() {
        super("OIDC ID token is invalid");
    }
}
