package io.github.akulebyakin.qopt.replay.snapshot;

import com.github.dockerjava.api.command.InspectContainerResponse;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * One isolated PostgreSQL container per verification job (ADR 0005, snapshot option B).
 *
 * <p>The registered {@code pg_dump -Fc} file is copied into a new container and restored once with {@code pg_restore}
 * into the template database, followed by {@code ANALYZE}. Variant databases are cloned with
 * {@code CREATE DATABASE ... TEMPLATE}, so they inherit data and statistics. A read-only analysis copy is created on
 * first use. Closing stops and removes the container, and with it every database. The module never connects to the
 * target database; its only input is the snapshot file.
 */
public final class SnapshotDatabase implements AutoCloseable {

    public static final String TEMPLATE = "qopt_template";
    static final String ANALYSIS = "qopt_analysis";
    static final String READER = "qopt_reader";
    private static final String DUMP_IN_CONTAINER = "/tmp/qopt-snapshot.dump";
    private static final Pattern DATABASE_NAME = Pattern.compile("[a-z][a-z0-9_]{0,62}");
    private static final List<String> RECORDED_SETTINGS = List.of(
            "server_version", "jit", "autovacuum", "shared_buffers", "work_mem", "effective_cache_size",
            "random_page_cost", "max_parallel_workers_per_gather", "fsync", "synchronous_commit",
            "default_statistics_target");

    private final PostgreSQLContainer container;
    private final SnapshotEvidence evidence;
    private AnalysisDatabase analysis;

    private SnapshotDatabase(PostgreSQLContainer container, SnapshotEvidence evidence) {
        this.container = container;
        this.evidence = evidence;
    }

    /** Starts the container and restores the snapshot into the template database. */
    public static SnapshotDatabase start(Path snapshotFile, ContainerSettings settings) {
        if (!Files.isRegularFile(snapshotFile)) {
            throw new IllegalArgumentException("snapshot file not found: " + snapshotFile);
        }
        String sha256 = sha256(snapshotFile);
        long size;
        try {
            size = Files.size(snapshotFile);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read snapshot file", e);
        }
        PostgreSQLContainer container = new PostgreSQLContainer(
                DockerImageName.parse(settings.image()).asCompatibleSubstituteFor("postgres"))
                .withDatabaseName("qopt_admin")
                .withUsername("qopt")
                .withPassword(randomSecret())
                .withSharedMemorySize(settings.shmBytes())
                // fsync=off: the copy is disposable and runs are rolled back, so durability is never measured
                .withCommand("postgres", "-c", "jit=off", "-c", "autovacuum=off",
                        "-c", "shared_buffers=" + settings.sharedBuffers(), "-c", "fsync=off")
                .withCreateContainerCmdModifier(cmd -> cmd.withHostConfig(cmd.getHostConfig()
                        .withNanoCPUs((long) (settings.cpus() * 1e9))
                        .withMemory(settings.memoryBytes())
                        .withMemorySwap(settings.memoryBytes())));
        try {
            container.start();
            restore(container, snapshotFile);
            SnapshotEvidence evidence = inspect(container, settings, sha256, size);
            return new SnapshotDatabase(container, evidence);
        } catch (RuntimeException e) {
            container.stop();
            throw e;
        } catch (Exception e) {
            container.stop();
            throw new IllegalStateException("snapshot restore failed: " + e.getMessage(), e);
        }
    }

    private static void restore(PostgreSQLContainer container, Path snapshotFile) throws Exception {
        container.copyFileToContainer(MountableFile.forHostPath(snapshotFile), DUMP_IN_CONTAINER);
        try (Connection c = adminConnection(container, "qopt_admin"); Statement st = c.createStatement()) {
            st.execute("create database " + TEMPLATE);
        }
        Container.ExecResult result = container.execInContainer("pg_restore", "--username=" + container.getUsername(),
                "--dbname=" + TEMPLATE, "--no-owner", "--no-privileges", "--exit-on-error", DUMP_IN_CONTAINER);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException("pg_restore exited with " + result.getExitCode() + ": " + result.getStderr());
        }
        container.execInContainer("rm", "-f", DUMP_IN_CONTAINER);
        try (Connection c = adminConnection(container, TEMPLATE); Statement st = c.createStatement()) {
            st.execute("analyze");
        }
        try (Connection c = adminConnection(container, "qopt_admin"); Statement st = c.createStatement()) {
            st.execute("alter database " + TEMPLATE + " with is_template true");
        }
    }

    private static SnapshotEvidence inspect(PostgreSQLContainer container, ContainerSettings settings, String sha256,
                                            long size) throws SQLException {
        InspectContainerResponse info = container.getContainerInfo();
        String imageId = info.getImageId();
        List<String> repoDigests = new ArrayList<>();
        try {
            List<String> digests = DockerClientFactory.instance().client().inspectImageCmd(imageId).exec().getRepoDigests();
            if (digests != null) {
                repoDigests.addAll(digests);
            }
        } catch (RuntimeException e) {
            repoDigests.add("unavailable: " + e.getClass().getSimpleName());
        }
        Map<String, String> pg = new LinkedHashMap<>();
        String version;
        try (Connection c = adminConnection(container, TEMPLATE); Statement st = c.createStatement()) {
            try (ResultSet rs = st.executeQuery("select name, setting, unit from pg_settings where name = any(array['"
                    + String.join("','", RECORDED_SETTINGS) + "']) order by name")) {
                while (rs.next()) {
                    String unit = rs.getString(3);
                    pg.put(rs.getString(1), rs.getString(2) + (unit == null ? "" : " (" + unit + ")"));
                }
            }
            try (ResultSet rs = st.executeQuery("select datcollate, datctype from pg_database where datname = current_database()")) {
                rs.next();
                pg.put("datcollate", rs.getString(1));
                pg.put("datctype", rs.getString(2));
            }
            try (ResultSet rs = st.executeQuery("select version()")) {
                rs.next();
                version = rs.getString(1);
            }
        }
        return new SnapshotEvidence(settings.image(), imageId, repoDigests, container.getContainerId(), settings.cpus(),
                settings.memoryBytes(), info.getHostConfig().getNanoCPUs(), info.getHostConfig().getMemory(),
                settings.shmBytes(), sha256, size, version, pg);
    }

    /** Creates a new database cloned from the template (data and statistics). */
    public void createVariant(String name) throws SQLException {
        requireName(name);
        try (Connection c = adminConnection(container, "qopt_admin"); Statement st = c.createStatement()) {
            st.execute("create database " + name + " template " + TEMPLATE);
        }
    }

    /** Opens an administrator connection to a variant database. */
    public Connection connect(String database) throws SQLException {
        requireName(database);
        return adminConnection(container, database);
    }

    /** Read-only analysis copy for EXPLAIN (track D, wave 3); created on first call. */
    public synchronized AnalysisDatabase analysisDatabase() throws SQLException {
        if (analysis == null) {
            String password = randomSecret();
            try (Connection c = adminConnection(container, "qopt_admin"); Statement st = c.createStatement()) {
                st.execute("create database " + ANALYSIS + " template " + TEMPLATE);
                st.execute("create role " + READER + " login nosuperuser nocreatedb nocreaterole password '" + password + "'");
                st.execute("alter role " + READER + " set default_transaction_read_only = on");
                st.execute("grant pg_read_all_data to " + READER);
            }
            analysis = new AnalysisDatabase(jdbcUrl(container, ANALYSIS), READER, password);
        }
        return analysis;
    }

    public SnapshotEvidence evidence() {
        return evidence;
    }

    public String containerId() {
        return container.getContainerId();
    }

    @Override
    public void close() {
        container.stop();
    }

    private static Connection adminConnection(PostgreSQLContainer container, String database) throws SQLException {
        return DriverManager.getConnection(jdbcUrl(container, database), container.getUsername(), container.getPassword());
    }

    private static String jdbcUrl(PostgreSQLContainer container, String database) {
        return "jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/" + database;
    }

    private static void requireName(String name) {
        if (!DATABASE_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("database name must match " + DATABASE_NAME.pattern() + ": " + name);
        }
    }

    private static String randomSecret() {
        byte[] bytes = new byte[18];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    static String sha256(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            int read;
            while ((read = in.read(buffer)) > 0) {
                md.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("cannot hash snapshot file", e);
        }
    }
}
