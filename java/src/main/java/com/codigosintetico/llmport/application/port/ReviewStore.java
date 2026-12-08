package com.codigosintetico.llmport.application.port;

import com.codigosintetico.llmport.domain.CodeReview;
import java.util.List;

/**
 * Secondary port: persistence for completed reviews. The application depends
 * on this abstraction; the concrete store (in-memory today, JPA/Redis
 * tomorrow) lives in the infrastructure ring.
 */
public interface ReviewStore {

    void save(CodeReview review);

    List<CodeReview> all();
}
