package net.messeb.tablewise.application.port;

import java.util.function.Supplier;

/** Runs work in one database transaction. */
public interface Transactions {

    <T> T inTransaction(Supplier<T> work);

    default void run(Runnable work) {
        inTransaction(() -> {
            work.run();
            return null;
        });
    }
}
