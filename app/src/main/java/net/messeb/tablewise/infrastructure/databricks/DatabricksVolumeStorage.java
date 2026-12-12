package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.files.DirectoryEntry;
import com.databricks.sdk.service.files.DownloadResponse;
import com.databricks.sdk.service.files.UploadRequest;
import net.messeb.tablewise.infrastructure.landing.FileStorage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** Landing zone in a Unity Catalog volume, written with the Files API. */
public class DatabricksVolumeStorage implements FileStorage {

    private final WorkspaceClient workspace;
    private final String volumeRoot;

    public DatabricksVolumeStorage(WorkspaceClient workspace, String volumeRoot) {
        this.workspace = workspace;
        this.volumeRoot = volumeRoot.endsWith("/") ? volumeRoot.substring(0, volumeRoot.length() - 1) : volumeRoot;
    }

    @Override
    public void write(String path, byte[] content) {
        workspace.files().upload(new UploadRequest()
                .setFilePath(location(path))
                .setContents(new ByteArrayInputStream(content))
                .setOverwrite(true));
    }

    @Override
    public byte[] read(String path) {
        DownloadResponse response = workspace.files().download(location(path));
        try (InputStream in = response.getContents()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public List<FileEntry> list(String directory) {
        List<FileEntry> entries = new ArrayList<>();
        for (DirectoryEntry entry : workspace.files().listDirectoryContents(location(directory))) {
            String relative = entry.getPath().startsWith(volumeRoot + "/") ? entry.getPath().substring(volumeRoot.length() + 1) : entry.getPath();
            entries.add(new FileEntry(relative, Boolean.TRUE.equals(entry.getIsDirectory()), entry.getFileSize()));
            if (entries.size() >= 500) break;
        }
        return entries;
    }

    @Override
    public String location(String path) {
        if (path == null || path.isBlank()) return volumeRoot;
        if (path.contains("..")) throw new IllegalArgumentException("Path leaves the volume: " + path);
        return volumeRoot + "/" + (path.startsWith("/") ? path.substring(1) : path);
    }
}
