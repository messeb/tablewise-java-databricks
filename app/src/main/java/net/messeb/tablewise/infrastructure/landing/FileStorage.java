package net.messeb.tablewise.infrastructure.landing;

import java.util.List;

/** File storage for the landing zone. Databricks: Unity Catalog volume. Local: a directory. */
public interface FileStorage {

    /** @param path relative to the landing root, for example {@code reservation_events/2026/12/12/x.json} */
    void write(String path, byte[] content);

    byte[] read(String path);

    List<FileEntry> list(String directory);

    /** Absolute location shown to users (volume path or local directory). */
    String location(String path);

    record FileEntry(String path, boolean directory, Long size) {}
}
