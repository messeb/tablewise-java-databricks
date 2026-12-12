package net.messeb.tablewise.domain.shared;

/** A business rule was broken. */
public class DomainException extends RuntimeException {
    public DomainException(String message) {
        super(message);
    }
}
