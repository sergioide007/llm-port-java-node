package com.codigosintetico.llmport.application;

public final class BudgetedPort implements LlmPort {
    private final LlmPort inner;
    private final String name;
    private final Price price;
    private final SpendLedger ledger;

    /** price == null significa "sin precio configurado": el proveedor se rechaza, no se cobra como gratis. */
    public BudgetedPort(LlmPort inner, String name, Price price, SpendLedger ledger) {
        this.inner = inner;
        this.name = name;
        this.price = price;
        this.ledger = ledger;
    }

    @Override
    public LlmResult execute(LlmRequest req) {
        if (price == null) return LlmResult.failure(LlmError.Category.PERMISSION, "PRICE_MISSING", "sin precio configurado para " + name, false);
        // Cota superior: un token por carácter de entrada, más el máximo de salida.
        long worst = price.cost(req.system().length() + req.user().length(), req.maxOutputTokens());
        if (worst > 0 && !ledger.tryReserve(worst)) {
            return LlmResult.failure(LlmError.Category.BUSINESS, "BUDGET_EXHAUSTED", "tope de gasto alcanzado", false);
        }
        LlmResult result;
        try {
            result = inner.execute(req);
        } catch (RuntimeException e) {
            if (worst > 0) ledger.release(worst);
            throw e;
        }
        if (worst > 0) {
            if (result instanceof LlmResult.Success s) ledger.settle(worst, price.cost(s.tokens().input(), s.tokens().output()));
            else ledger.release(worst);
        }
        return result;
    }
}
