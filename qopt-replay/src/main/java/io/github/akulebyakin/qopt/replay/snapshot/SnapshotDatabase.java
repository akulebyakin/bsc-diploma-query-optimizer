package io.github.akulebyakin.qopt.replay.snapshot;

import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.model.HostConfig;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import org.postgresql.Driver;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.Container;
import org.testcontainers.containers.ContainerFetchException;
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
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One isolated PostgreSQL container per verification job (ADR 0005, snapshot option B).
 *
 * <p>The registered {@code pg_dump -Fc} file is copied into a new container, its SHA-256 is checked inside the
 * container against the host value, and it is restored once with {@code pg_restore} into the template database,
 * followed by {@code ANALYZE}. Afterwards the template accepts no connections; variant databases are cloned from it
 * with {@code CREATE DATABASE ... TEMPLATE ... STRATEGY = FILE_COPY}, so they inherit data and statistics. Only the
 * administrator may connect to the template and the variants; the read-only analysis role may connect only to its own
 * copy. Closing stops and removes the container, and with it every database. The module never connects to the target
 * database; its only input is the snapshot file.
 *
 * <p>Start-up fails unless the image's repository digests contain the pinned digest and the cgroup limits inside the
 * container match the requested CPU and memory limits.
 */
public final class SnapshotDatabase implements AutoCloseable {

    public static final String TEMPLATE = "qopt_template";
    /** Set explicitly in every replay connection URL (pgjdbc default); recorded in the evidence. */
    public static final int PREPARE_THRESHOLD = 5;
    static final String ADMIN = "qopt_admin";
    static final String ANALYSIS = "qopt_analysis";
    static final String READER = "qopt_reader";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String DUMP_IN_CONTAINER = "/tmp/qopt-snapshot.dump";
    private static final Pattern DATABASE_NAME = Pattern.compile("[a-z][a-z0-9_]{0,62}");
    private static final Pattern DUMPED_FROM = Pattern.compile("Dumped from database version: (\\S+.*)");
    private static final Pattern DUMPED_BY = Pattern.compile("Dumped by pg_dump version: (\\S+.*)");
    private static final List<String> RECORDED_SETTINGS = List.of(
            "server_version", "jit", "autovacuum", "shared_buffers", "work_mem", "effective_cache_size",
            "random_page_cost", "max_parallel_workers_per_gather", "fsync", "synchronous_commit",
            "default_statistics_target", "plan_cache_mode");

    private final PostgreSQLContainer container;
    private final SnapshotEvidence evidence;
    private final Object analysisLock = new Object();
    private AnalysisDatabase analysis;

    private SnapshotDatabase(PostgreSQLContainer container, SnapshotEvidence evidence) {
        this.container = container;
        this.evidence = evidence;
    }

    /**
     * Starts the container, checks image and limits, and restores the snapshot into the template database. Without a
     * configured image the container has the PostgreSQL version of the copy (ADR 0074); when that image cannot be
     * fetched, the default image is used. A version other than the copy's is noted in the evidence.
     */
    public static SnapshotDatabase start(Path snapshotFile, ContainerSettings settings) {
        if (!Files.isRegularFile(snapshotFile)) {
            throw new IllegalArgumentException("snapshot file not found: " + snapshotFile);
        }
        ContainerSettings chosen = settings.forCopy(header(snapshotFile));
        try {
            return startWith(snapshotFile, chosen);
        } catch (ContainerFetchException e) {
            if (settings.image() != null || ContainerSettings.DEFAULT_IMAGE.equals(chosen.image())) {
                throw e;
            }
            return startWith(snapshotFile, chosen.withImage(ContainerSettings.DEFAULT_IMAGE));
        }
    }

    /** The header of the dump, or null when it is no custom-format archive ({@code pg_restore} then reports it). */
    private static DumpHeader.Info header(Path snapshotFile) {
        try (InputStream in = Files.newInputStream(snapshotFile)) {
            return DumpHeader.read(in).orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static SnapshotDatabase startWith(Path snapshotFile, ContainerSettings settings) {
        String sha256 = sha256(snapshotFile);
        long size;
        try {
            size = Files.size(snapshotFile);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read snapshot file", e);
        }
        PostgreSQLContainer container = new PostgreSQLContainer(
                DockerImageName.parse(settings.image()).asCompatibleSubstituteFor("postgres"))
                .withDatabaseName(ADMIN)
                .withUsername("qopt")
                .withPassword(randomSecret())
                .withSharedMemorySize(settings.shmBytes())
                // fsync=off: the copy is disposable and runs are rolled back (ADR 0005 amendment)
                .withCommand("postgres", "-c", "jit=off", "-c", "autovacuum=off",
                        "-c", "shared_buffers=" + settings.sharedBuffers(), "-c", "fsync=off")
                .withCreateContainerCmdModifier(cmd -> cmd.withHostConfig(
                        Objects.requireNonNullElseGet(cmd.getHostConfig(), HostConfig::new)
                        .withNanoCPUs((long) (settings.cpus() * 1e9))
                        .withMemory(settings.memoryBytes())
                        .withMemorySwap(settings.memoryBytes())));
        try {
            container.start();
            List<String> notes = new ArrayList<>();
            List<String> repoDigests = checkImage(container, settings);
            String[] cgroup = checkLimits(container, settings, notes);
            String[] dumpVersions = restore(container, snapshotFile, sha256, settings.restoreTimeout());
            versionNote(dumpVersions[0], container).ifPresent(notes::add);
            SnapshotEvidence evidence = inspect(container, settings, repoDigests, cgroup, sha256, size, dumpVersions, notes);
            return new SnapshotDatabase(container, evidence);
        } catch (Throwable e) {
            try {
                container.stop();
            } catch (RuntimeException stop) {
                e.addSuppressed(stop);
            }
            if (e instanceof RuntimeException r) {
                throw r;
            }
            if (e instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("snapshot restore failed: " + e.getMessage(), e);
        }
    }

    /** Says that the copy comes from another major version than the server it was restored into. */
    private static Optional<String> versionNote(String dumpedFrom, PostgreSQLContainer container) throws SQLException {
        if (dumpedFrom == null) {
            return Optional.empty();
        }
        try (Connection c = adminConnection(container, ADMIN)) {
            String server = c.getMetaData().getDatabaseProductVersion();
            return major(dumpedFrom) == major(server) ? Optional.empty()
                    : Optional.of("the database copy comes from PostgreSQL " + version(dumpedFrom)
                            + " but was tested on " + version(server) + "; plans can differ between major versions");
        }
    }

    /** {@code 17.6} of {@code 17.6 (Debian 17.6-1.pgdg13+1)}. */
    private static String version(String full) {
        return full.split("\\s", 2)[0];
    }

    private static List<String> checkImage(PostgreSQLContainer container, ContainerSettings settings) {
        String imageId = container.getContainerInfo().getImageId();
        List<String> digests = DockerClientFactory.instance().client().inspectImageCmd(imageId).exec().getRepoDigests();
        List<String> repoDigests = digests == null ? List.of() : List.copyOf(digests);
        if (repoDigests.stream().noneMatch(d -> d.endsWith("@" + settings.digest()))) {
            throw new IllegalStateException("image " + imageId + " does not carry the pinned digest " + settings.digest()
                    + " (repository digests: " + repoDigests + ")");
        }
        return repoDigests;
    }

    /** Reads the cgroup v2 limits inside the container; fails if they differ from the request. */
    private static String[] checkLimits(PostgreSQLContainer container, ContainerSettings settings, List<String> notes)
            throws Exception {
        Container.ExecResult cpu = container.execInContainer("cat", "/sys/fs/cgroup/cpu.max");
        Container.ExecResult mem = container.execInContainer("cat", "/sys/fs/cgroup/memory.max");
        if (cpu.getExitCode() != 0 || mem.getExitCode() != 0) {
            notes.add("cgroup v2 limits not readable inside the container; only the Docker host configuration was checked");
            return new String[] {null, null};
        }
        String cpuMax = cpu.getStdout().trim();
        String memoryMax = mem.getStdout().trim();
        String[] parts = cpuMax.split("\\s+");
        double cpus = "max".equals(parts[0]) ? Double.POSITIVE_INFINITY : Double.parseDouble(parts[0]) / Double.parseDouble(parts[1]);
        if (Math.abs(cpus - settings.cpus()) > 1e-6) {
            throw new IllegalStateException("cgroup cpu.max '" + cpuMax + "' does not match the requested " + settings.cpus() + " CPUs");
        }
        if (!memoryMax.equals(Long.toString(settings.memoryBytes()))) {
            throw new IllegalStateException("cgroup memory.max '" + memoryMax + "' does not match the requested "
                    + settings.memoryBytes() + " bytes");
        }
        return new String[] {cpuMax, memoryMax};
    }

    /** Returns {dumpedFrom, dumpedBy}. */
    private static String[] restore(PostgreSQLContainer container, Path snapshotFile, String sha256, Duration timeout)
            throws Exception {
        container.copyFileToContainer(MountableFile.forHostPath(snapshotFile), DUMP_IN_CONTAINER);
        Container.ExecResult sum = container.execInContainer("sha256sum", DUMP_IN_CONTAINER);
        if (sum.getExitCode() != 0 || !sum.getStdout().startsWith(sha256 + " ")) {
            throw new IllegalStateException("snapshot changed between hashing and copying: host " + sha256
                    + ", container " + sum.getStdout().trim());
        }
        Container.ExecResult list = container.execInContainer("pg_restore", "--list", DUMP_IN_CONTAINER);
        if (list.getExitCode() != 0) {
            throw new IllegalStateException("pg_restore cannot read the snapshot: " + list.getStderr());
        }
        String dumpedFrom = header(DUMPED_FROM, list.getStdout());
        String dumpedBy = header(DUMPED_BY, list.getStdout());
        try (Connection c = adminConnection(container, ADMIN); Statement st = c.createStatement()) {
            int serverMajor;
            try (ResultSet rs = st.executeQuery("select current_setting('server_version_num')::int / 10000")) {
                rs.next();
                serverMajor = rs.getInt(1);
            }
            if (dumpedFrom != null && major(dumpedFrom) > serverMajor) {
                throw new ReplayRefusedException("snapshot was dumped from PostgreSQL " + dumpedFrom
                        + ", newer than the replay server " + serverMajor);
            }
            st.execute("revoke connect on database " + ADMIN + " from public");
            st.execute("create database " + TEMPLATE);
            st.execute("revoke connect on database " + TEMPLATE + " from public");
        }
        Container.ExecResult result = execWithTimeout(container, timeout, "pg_restore",
                "--username=" + container.getUsername(), "--dbname=" + TEMPLATE, "--no-owner", "--no-privileges",
                "--exit-on-error", DUMP_IN_CONTAINER);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException("pg_restore exited with " + result.getExitCode() + ": " + result.getStderr());
        }
        container.execInContainer("rm", "-f", DUMP_IN_CONTAINER);
        try (Connection c = adminConnection(container, TEMPLATE); Statement st = c.createStatement()) {
            st.execute("analyze");
        }
        try (Connection c = adminConnection(container, ADMIN); Statement st = c.createStatement()) {
            // an open session on the template would make CREATE DATABASE ... TEMPLATE fail
            st.execute("alter database " + TEMPLATE + " with is_template true allow_connections false");
        }
        return new String[] {dumpedFrom, dumpedBy};
    }

    private static Container.ExecResult execWithTimeout(PostgreSQLContainer container, Duration timeout, String... command)
            throws Exception {
        CompletableFuture<Container.ExecResult> future = CompletableFuture.supplyAsync(() -> {
            try {
                return container.execInContainer(command);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException(command[0] + " did not finish within " + timeout, e);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    private static SnapshotEvidence inspect(PostgreSQLContainer container, ContainerSettings settings,
                                            List<String> repoDigests, String[] cgroup, String sha256, long size,
                                            String[] dumpVersions, List<String> notes) throws SQLException {
        InspectContainerResponse info = container.getContainerInfo();
        Map<String, String> pg = new LinkedHashMap<>();
        String version;
        String driver;
        try (Connection c = adminConnection(container, ADMIN); Statement st = c.createStatement()) {
            driver = c.getMetaData().getDriverVersion();
            try (ResultSet rs = st.executeQuery("select name, setting, unit from pg_settings where name = any(array['"
                    + String.join("','", RECORDED_SETTINGS) + "']) order by name")) {
                while (rs.next()) {
                    String unit = rs.getString(3);
                    pg.put(rs.getString(1), rs.getString(2) + (unit == null ? "" : " (" + unit + ")"));
                }
            }
            try (ResultSet rs = st.executeQuery("select datcollate, datctype from pg_database where datname = '" + TEMPLATE + "'")) {
                rs.next();
                pg.put("datcollate", rs.getString(1));
                pg.put("datctype", rs.getString(2));
            }
            try (ResultSet rs = st.executeQuery("select version()")) {
                rs.next();
                version = rs.getString(1);
            }
        }
        String java = System.getProperty("java.vm.vendor") + " " + System.getProperty("java.runtime.version");
        return new SnapshotEvidence(settings.image(), info.getImageId(), repoDigests, container.getContainerId(),
                settings.cpus(), settings.memoryBytes(), info.getHostConfig().getNanoCPUs(),
                info.getHostConfig().getMemory(), cgroup[0], cgroup[1], settings.shmBytes(), sha256, size,
                dumpVersions[0], dumpVersions[1], version, pg, driver == null ? Driver.getVersion() : driver,
                PREPARE_THRESHOLD, java, notes);
    }

    /** Creates a new database cloned from the template (data and statistics); only the administrator may connect. */
    public void createVariant(String name) throws SQLException {
        requireName(name);
        try (Connection c = adminConnection(container, ADMIN); Statement st = c.createStatement()) {
            st.execute("create database " + name + " template " + TEMPLATE + " strategy = file_copy");
            st.execute("revoke connect on database " + name + " from public");
        }
    }

    /**
     * Ends logins that take longer. An application that is paused in the middle of a login otherwise holds up every
     * {@code DROP DATABASE}, which waits for all server processes, for PostgreSQL's default of a minute (ADR 0093).
     */
    public void limitLogins(Duration timeout) throws SQLException {
        try (Connection c = adminConnection(container, ADMIN); Statement st = c.createStatement()) {
            st.execute("alter system set authentication_timeout = " + Math.max(1, timeout.toSeconds()));
            st.execute("select pg_reload_conf()");
        }
    }

    /**
     * Turns a variant into a template of its own (ADR 0093): the copy after an application has migrated it. Ends its
     * sessions first; afterwards it accepts no connections and {@link #recreateVariant} clones it.
     */
    public void freezeVariant(String variant, String template) throws SQLException {
        requireName(variant);
        requireName(template);
        try (Connection c = adminConnection(container, variant); Statement st = c.createStatement()) {
            st.execute("analyze");
        }
        try (Connection c = adminConnection(container, ADMIN); Statement st = c.createStatement()) {
            st.execute("alter database " + variant + " with allow_connections false");
            st.execute("select pg_terminate_backend(pid, 5000) from pg_stat_activity where datname = '" + variant + "'");
            st.execute("alter database " + variant + " rename to " + template);
            st.execute("alter database " + template + " with is_template true");
        }
    }

    /** Replaces a variant by a new clone of a frozen template; open sessions on the old one are ended. */
    public void recreateVariant(String name, String template) throws SQLException {
        requireName(name);
        requireName(template);
        try (Connection c = adminConnection(container, ADMIN); Statement st = c.createStatement()) {
            st.execute("drop database if exists " + name + " with (force)");
            st.execute("create database " + name + " template " + template + " strategy = file_copy");
            st.execute("revoke connect on database " + name + " from public");
        }
    }

    /** Administrator of this disposable container, for an application under test that needs its own login. */
    public String username() {
        return container.getUsername();
    }

    /** Random password of {@link #username()}, valid for this container only. */
    public String password() {
        return container.getPassword();
    }

    /** Opens an administrator connection to a variant database. */
    public Connection connect(String database) throws SQLException {
        requireName(database);
        return adminConnection(container, database);
    }

    /** Read-only analysis copy for EXPLAIN (track D, wave 3); created on first call. */
    public AnalysisDatabase analysisDatabase() throws SQLException {
        synchronized (analysisLock) {
            if (analysis == null) {
                String password = randomSecret();
                try (Connection c = adminConnection(container, ADMIN); Statement st = c.createStatement()) {
                    st.execute("create database " + ANALYSIS + " template " + TEMPLATE + " strategy = file_copy");
                    st.execute("revoke connect on database " + ANALYSIS + " from public");
                    st.execute("create role " + READER + " login nosuperuser nocreatedb nocreaterole password '" + password + "'");
                    st.execute("alter role " + READER + " set default_transaction_read_only = on");
                    st.execute("grant pg_read_all_data to " + READER);
                    st.execute("grant connect on database " + ANALYSIS + " to " + READER);
                }
                analysis = new AnalysisDatabase(jdbcUrl(container, ANALYSIS), READER, password);
            }
            return analysis;
        }
    }

    /** JDBC URL of a database in the container (for tests that check which roles may connect where). */
    public String jdbcUrl(String database) {
        requireName(database);
        return jdbcUrl(container, database);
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

    private static String header(Pattern pattern, String listing) {
        Matcher m = pattern.matcher(listing);
        return m.find() ? m.group(1).trim() : null;
    }

    static int major(String version) {
        Matcher m = Pattern.compile("^(\\d+)").matcher(version);
        if (!m.find()) {
            throw new IllegalArgumentException("unparsable version: " + version);
        }
        return Integer.parseInt(m.group(1));
    }

    private static Connection adminConnection(PostgreSQLContainer container, String database) throws SQLException {
        return DriverManager.getConnection(jdbcUrl(container, database), container.getUsername(), container.getPassword());
    }

    private static String jdbcUrl(PostgreSQLContainer container, String database) {
        return "jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/" + database
                + "?prepareThreshold=" + PREPARE_THRESHOLD;
    }

    private static void requireName(String name) {
        if (!DATABASE_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("database name must match " + DATABASE_NAME.pattern() + ": " + name);
        }
    }

    private static String randomSecret() {
        byte[] bytes = new byte[18];
        SECURE_RANDOM.nextBytes(bytes);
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
