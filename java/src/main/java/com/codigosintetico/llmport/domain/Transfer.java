package com.codigosintetico.llmport.domain;

public record Transfer(String id, Money amount, String source, String target, int earlierTransfers) {}
