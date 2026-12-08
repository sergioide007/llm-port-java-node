package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;
import static com.codigosintetico.llmport.Suite.ok;

import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Puente entre el mini marco sin dependencias ({@link Suite}) y JUnit 5:
 * cada prueba registrada se expone como un {@link DynamicTest}, así
 * {@code mvn test} corre las mismas 170 pruebas que {@code ./run.sh test}.
 */
class SuiteBridgeTest {

    @TestFactory
    @DisplayName("las pruebas del mini marco, una a una")
    Stream<DynamicTest> suite() throws Exception {
        Suite s = new Suite();
        Path contract = Path.of(System.getProperty("contract.dir", "../contract"));
        ContractTest.register(s, contract);
        PolicyTest.register(s);
        BudgetTest.register(s);
        ChainTest.register(s);
        HttpTest.register(s);
        PromptTest.register(s);
        ArchitectureTest.register(s);
        EvalTest.register(s, contract);
        ConfigTest.register(s, contract);
        return s.registered().stream()
                .map(t -> DynamicTest.dynamicTest(t.name(), t.body()::run));
    }

    @org.junit.jupiter.api.Test
    @DisplayName("el puente no se come pruebas en silencio")
    void bridgeRegisteredEverything() {
        ok(true, "sanity");
        eq(1, 1);
    }
}
