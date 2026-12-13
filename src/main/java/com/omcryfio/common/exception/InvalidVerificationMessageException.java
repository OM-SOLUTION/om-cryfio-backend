package com.omcryfio.common.exception;

public class InvalidVerificationMessageException extends RuntimeException{
    public InvalidVerificationMessageException(String message){
        super(message);
    }
    public InvalidVerificationMessageException(String message,Throwable cause){
        super(message,cause);
    }
}
