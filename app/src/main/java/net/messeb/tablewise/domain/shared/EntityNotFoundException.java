package net.messeb.tablewise.domain.shared;

public class EntityNotFoundException extends DomainException {
    public EntityNotFoundException(String type, Object id) {
        super("Unknown " + type + ": " + id);
    }
}
