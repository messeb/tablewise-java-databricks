package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import net.messeb.tablewise.infrastructure.landing.FileStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Landing zone on the local disk. Stand-in for the Unity Catalog volume. */
@Component
public class LocalFileStorage implements FileStorage {

    private final Path root;

    public LocalFileStorage(TablewiseProperties properties) {
        this.root = Path.of(properties.local().volumeDir()).toAbsolutePath().normalize();
    }

    @Override
    public void write(String path, byte[] content) {
        Path target = resolve(path);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public byte[] read(String path) {
        try {
            return Files.readAllBytes(resolve(path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public List<FileEntry> list(String directory) {
        Path dir = resolve(directory);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.sorted()
                    .map(p -> new FileEntry(root.relativize(p).toString(), Files.isDirectory(p), size(p)))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String location(String path) {
        return resolve(path).toString();
    }

    private Path resolve(String path) {
        Path resolved = root.resolve(path == null ? "" : path).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Path leaves the landing root: " + path);
        }
        return resolved;
    }

    private static Long size(Path p) {
        try {
            return Files.isDirectory(p) ? null : Files.size(p);
        } catch (IOException e) {
            return null;
        }
    }
}
