package com.cartati.acquirer.merchant.exception;

import org.springframework.http.HttpStatus;

/** The caller is authenticated but this merchant is not theirs (MER-02 / FORBIDDEN). */
public class ForbiddenException extends BusinessException {

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
