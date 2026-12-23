package com.kitchensink.member;

public class InvalidCursorException extends RuntimeException {

    public InvalidCursorException() {
        super("Unknown page position");
    }
}
