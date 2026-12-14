package com.overcode250204.identityservice.exception;

import com.overcode250204.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class RoleNotFoundException extends ResourceNotFoundException {
    public RoleNotFoundException(UUID roleId) {
        super(IdentityErrorCode.ROLE_NOT_FOUND, "Role not found: " + roleId);
    }
}
