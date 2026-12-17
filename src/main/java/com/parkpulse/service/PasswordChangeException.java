package com.parkpulse.service;

/** Exceção de negócio lançada quando a alteração de senha falha na validação. */
public class PasswordChangeException extends RuntimeException {

    public PasswordChangeException(String message) {
        super(message);
    }
}
