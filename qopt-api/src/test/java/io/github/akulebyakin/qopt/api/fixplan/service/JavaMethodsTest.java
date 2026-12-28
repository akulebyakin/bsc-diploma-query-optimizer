package io.github.akulebyakin.qopt.api.fixplan.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.api.fixplan.service.JavaMethods.Lines;

import org.junit.jupiter.api.Test;

class JavaMethodsTest {

    private static final String SOURCE = """
            package shop;

            /** petTypes() { is only named here } */
            class ReportController {
                ReportController(Types types) {
                    this.types = types;
                }

                @GetMapping("/reports/pet-types")
                List<String> petTypes(@RequestParam(name = "a)") String a)
                        throws IOException, SQLException {
                    if (a.isEmpty()) {
                        log("} petTypes() {" + '}');
                    }
                    return names(types.petTypes(), "\\"");
                }

                List<String> names(List<Type> first) {
                    return first.stream().map(t -> new names(t) { }).toList();
                }

                List<String> names(List<Type> first, String text) {
                    return List.of(\"""
                            } names(first) {
                            \""");
                }

                abstract void later();
            }
            """;

    @Test
    void aDeclarationRunsFromItsNameToTheEndOfItsBody() {
        assertThat(JavaMethods.find(SOURCE, "petTypes")).containsExactly(new Lines(10, 16));
    }

    @Test
    void aConstructorIsFoundByTheNameOfItsClass() {
        assertThat(JavaMethods.find(SOURCE, "ReportController")).containsExactly(new Lines(5, 7));
    }

    @Test
    void everyOverloadIsFoundAndCallsAreNot() {
        assertThat(JavaMethods.find(SOURCE, "names")).containsExactly(new Lines(18, 20), new Lines(22, 26));
    }

    @Test
    void aMethodWithoutABodyOrAnUnknownOneIsNotFound() {
        assertThat(JavaMethods.find(SOURCE, "later")).isEmpty();
        assertThat(JavaMethods.find(SOURCE, "gone")).isEmpty();
        assertThat(JavaMethods.find("class A { void open() { \"", "open")).isEmpty();
    }
}
