package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;

/** A catalog with the tables and indexes the test puts in. */
final class StubSession implements AnalysisDatabase.Session {

    final List<AnalysisDatabase.Table> tables = new ArrayList<>();
    final List<AnalysisDatabase.IndexEntry> indexes = new ArrayList<>();
    /** Columns of every table, as text. */
    final List<String> columns = new ArrayList<>();

    final List<AnalysisDatabase.ForeignKey> foreignKeysWithoutIndex = new ArrayList<>();

    @Override
    public List<AnalysisDatabase.ForeignKey> foreignKeysWithoutIndex() {
        return foreignKeysWithoutIndex;
    }

    StubSession table(String name, double rows) {
        tables.add(new AnalysisDatabase.Table(tables.size() + 1, "public", name, rows));
        return this;
    }

    StubSession index(String table, String name, boolean primary, boolean unique, boolean constraint,
                      String signature) {
        indexes.add(new AnalysisDatabase.IndexEntry("public", table, name, primary, unique, constraint,
                "CREATE INDEX " + name + " ON public." + table + " USING btree (" + signature + ")", signature));
        return this;
    }

    @Override
    public int serverMajorVersion() {
        return 18;
    }

    @Override
    public String explainGenericPlan(String positionalSql) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<AnalysisDatabase.Table> table(String schema, String relationName) {
        return tables.stream().filter(t -> t.name().equals(relationName)).findFirst();
    }

    @Override
    public Map<String, AnalysisDatabase.Column> columns(long tableOid) {
        return columns.stream().collect(Collectors.toMap(c -> c,
                c -> new AnalysisDatabase.Column(c, "text", "c", "C", false)));
    }

    @Override
    public List<AnalysisDatabase.Index> indexes(long tableOid) {
        String name = tables.stream().filter(t -> t.oid() == tableOid).findFirst().orElseThrow().name();
        return indexes.stream().filter(i -> i.table().equals(name)).map(i -> new AnalysisDatabase.Index(i.name(),
                "btree", true, false, List.of(i.signature()), List.of("text_ops"))).toList();
    }

    @Override
    public Optional<String> referencedTable(long tableOid, String column) {
        return Optional.empty();
    }

    @Override
    public Optional<String> primaryKey(long tableOid) {
        return Optional.empty();
    }

    @Override
    public boolean references(long tableOid, long referencedOid) {
        return false;
    }

    @Override
    public List<AnalysisDatabase.IndexEntry> indexCatalog() {
        return indexes;
    }

    @Override
    public void close() {
    }
}
