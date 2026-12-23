package com.creedpetitt.jrun.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Persists the orchestrator server URL and JWT locally with owner-only permissions.
 */
public class CredentialStore {

    private static final Set<PosixFilePermission> DIR_PERMS =
            PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> FILE_PERMS =
            PosixFilePermissions.fromString("rw-------");

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    public record Credentials(String serverUrl, String accessToken) {}

    private final Path filePath;

    public CredentialStore() {
        this(resolveDefaultPath(
                System.getProperty("os.name", ""),
                System.getenv("APPDATA"),
                System.getenv("XDG_CONFIG_HOME"),
                System.getProperty("user.home")));
    }

    public CredentialStore(Path filePath) {
        this.filePath = filePath;
    }

    public Path filePath() {
        return filePath;
    }

    public Optional<Credentials> load() throws IOException {
        if (!Files.exists(filePath)) {
            return Optional.empty();
        }
        return Optional.of(MAPPER.readValue(Files.readString(filePath), Credentials.class));
    }

    public void save(Credentials credentials) throws IOException {
        Path parent = filePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
            applyPosixPermissionsIfSupported(parent, DIR_PERMS);
        }

        // Write to a restricted temp file in the same directory before replacing
        Path tempFile = Files.createTempFile(parent != null ? parent : Path.of("."), "credentials-", ".tmp");
        try {
            applyPosixPermissionsIfSupported(tempFile, FILE_PERMS);
            Files.writeString(tempFile, MAPPER.writeValueAsString(credentials) + System.lineSeparator());
            Files.move(tempFile, filePath, StandardCopyOption.REPLACE_EXISTING);
            applyPosixPermissionsIfSupported(filePath, FILE_PERMS);
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    public boolean delete() throws IOException {
        return Files.deleteIfExists(filePath);
    }

    static Path resolveDefaultPath(String osName, String appData, String xdgConfigHome, String userHome) {
        if (osName.toLowerCase(Locale.ROOT).contains("win") && appData != null && !appData.isBlank()) {
            return Path.of(appData, "jrun", "credentials.json");
        }
        Path configBase = (xdgConfigHome != null && !xdgConfigHome.isBlank())
                ? Path.of(xdgConfigHome)
                : Path.of(userHome, ".config");
        return configBase.resolve("jrun").resolve("credentials.json");
    }

    private static void applyPosixPermissionsIfSupported(Path path, Set<PosixFilePermission> perms) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(path, perms);
        }
    }
}