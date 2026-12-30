package com.shopassist.extract;

/** The model answered, but never with something we can use. */
public class ExtractionException extends RuntimeException {

    public ExtractionException(String message) {
        super(message);
    }
}
