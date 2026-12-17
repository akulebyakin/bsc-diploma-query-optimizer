package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;

/** A catalog with the tables and indexes the test puts in. */
final class StubSession implements AnalysisDatabase.Session {

    final List<AnalysisDatabase.Table> tables = new ArrayList<>();
    final List<AnalysisDatabase.IndexEntry> indexes = new ArrayList<>();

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
        return Map.of();
    }

    @Override
    public List<AnalysisDatabase.Index> indexes(long tableOid) {
        return List.of();
    }

    @Override
    public Optional<String> referencedTable(long tableOid, String column) {
        return Optional.empty();
    }

    @Override
    public List<AnalysisDatabase.IndexEntry> indexCatalog() {
        return indexes;
    }

    @Override
    public void close() {
    }
}
