package io.github.akulebyakin.qopt.compare;

import io.github.akulebyakin.qopt.compare.sample.SampleApplication;
import org.testcontainers.containers.Container;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Images and database copy of the sample application, built from the classes and libraries of this test run. */
final class Sample {

    static final String REPOSITORY = "qopt-compare-sample";
    static final String SNAPSHOT = "shop.dump";
    private static final String JAVA_IMAGE = "eclipse-temurin"
            + "@sha256:29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b";

    private Sample() {
    }

    static String image(String variant) {
        return REPOSITORY + ":" + variant.toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static void buildImages(String... variants) {
        ImageFromDockerfile base = new ImageFromDockerfile(REPOSITORY + ":base", false);
        List<String> classPath = Arrays.asList(System.getProperty("java.class.path").split(File.pathSeparator));
        int number = 0;
        for (String entry : classPath) {
            Path path = Path.of(entry);
            if (entry.endsWith(".jar") && Files.isRegularFile(path)) {
                // two artifacts can have the same file name
                base.withFileFromPath("lib/" + number++ + "-" + path.getFileName(), path);
            } else if (entry.endsWith("test-classes")) {
                base.withFileFromPath("classes", path);
            }
        }
        base.withDockerfileFromBuilder(b -> b.from(JAVA_IMAGE).copy("lib", "/app/lib").copy("classes", "/app/classes")
                .entryPoint("java", "-cp", "/app/classes:/app/lib/*", SampleApplication.class.getName()).build()).get();
        for (String variant : variants) {
            new ImageFromDockerfile(image(variant), false).withDockerfileFromBuilder(
                    b -> b.from(REPOSITORY + ":base").env("SAMPLE_VARIANT", variant).build()).get();
        }
    }

    /** 200 orders with three items each, and ten orders without any. */
    static void dump(Path folder) throws Exception {
        try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.0")) {
            postgres.start();
            exec(postgres, "psql", "-v", "ON_ERROR_STOP=1", "-U", postgres.getUsername(), "-d", postgres.getDatabaseName(),
                    "-c", """
                    create table orders (id bigint primary key, customer text not null, status text not null,
                      shipped_at timestamptz);
                    create table order_item (id bigint primary key, order_id bigint not null references orders,
                      name text not null, price bigint not null);
                    create index order_item_order on order_item (order_id);
                    create table report (id bigint generated always as identity primary key, origin text not null,
                      total bigint not null, created_at timestamptz not null);
                    insert into orders select g, 'customer-' || g, 'NEW', null from generate_series(1, 210) g;
                    insert into order_item select g, (g - 1) / 3 + 1, 'item-' || g, g % 90 from generate_series(1, 600) g;
                    """);
            exec(postgres, "pg_dump", "-Fc", "-U", postgres.getUsername(), "-d", postgres.getDatabaseName(), "-f", "/tmp/d");
            postgres.copyFileFromContainer("/tmp/d", folder.resolve(SNAPSHOT).toString());
        }
    }

    private static void exec(PostgreSQLContainer postgres, String... command) throws Exception {
        Container.ExecResult result = postgres.execInContainer(command);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException(command[0] + " failed: " + result.getStderr());
        }
    }
}
