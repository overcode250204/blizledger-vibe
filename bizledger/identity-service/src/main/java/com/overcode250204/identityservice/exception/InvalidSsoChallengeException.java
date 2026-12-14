package com.overcode250204.identityservice.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.UNAUTHORIZED)
public class InvalidSsoChallengeException extends RuntimeException {
    public InvalidSsoChallengeException() {
        super("SSO login challenge is invalid or expired");
    }
}
