package com.kitchensink.member;

/** The requested page position or sort order does not exist. */
public class InvalidPageException extends RuntimeException {

    public InvalidPageException(String message) {
        super(message);
    }
}
