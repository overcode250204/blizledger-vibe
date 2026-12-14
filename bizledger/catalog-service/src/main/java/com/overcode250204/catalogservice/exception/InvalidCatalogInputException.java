package com.overcode250204.catalogservice.exception;

import com.overcode250204.common.exception.InvalidStateException;

public class InvalidCatalogInputException extends InvalidStateException {
    public InvalidCatalogInputException(String detail) {
        super(CatalogErrorCode.INVALID_CATALOG_INPUT, detail);
    }
}
