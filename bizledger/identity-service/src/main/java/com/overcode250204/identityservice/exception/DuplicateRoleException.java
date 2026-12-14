package com.overcode250204.identityservice.exception;

import com.overcode250204.common.exception.DuplicateResourceException;

public class DuplicateRoleException extends DuplicateResourceException {
    public DuplicateRoleException(String code) {
        super(IdentityErrorCode.ROLE_ALREADY_EXISTS, "Role code is already registered: " + code);
    }
}
