package com.codigosintetico.llmport;

import java.nio.file.Path;

public final class AllTests {
    public static void main(String[] args) throws Exception {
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
        int failed = s.run(args.length > 0 ? args[0] : null);
        System.exit(failed == 0 ? 0 : 1);
    }
}
