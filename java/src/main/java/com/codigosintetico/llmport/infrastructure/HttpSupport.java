package com.codigosintetico.llmport.infrastructure;

import com.codigosintetico.llmport.application.Json;
import com.codigosintetico.llmport.application.LlmError.Category;
import com.codigosintetico.llmport.application.LlmResult;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

final class HttpSupport {
    private HttpSupport() {}

    sealed interface Posted permits Ok, Fail {}

    record Ok(Object json) implements Posted {}

    record Fail(LlmResult.Failure failure) implements Posted {}

    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    /** Los mensajes de error nunca llevan la clave ni el cuerpo de la respuesta: solo el código. */
    static LlmResult.Failure byStatus(int status) {
        String code = "HTTP_" + status;
        if (status == 408 || status == 429 || status >= 500) return LlmResult.failure(Category.TRANSIENT, code, "el proveedor respondió " + status, true);
        if (status == 401 || status == 403) return LlmResult.failure(Category.PERMISSION, code, "credenciales rechazadas (" + status + ")", false);
        return LlmResult.failure(Category.VALIDATION, code, "petición rechazada (" + status + ")", false);
    }

    static LlmResult.Failure bad() {
        return LlmResult.failure(Category.TRANSIENT, "BAD_RESPONSE", "la respuesta no trae contenido", true);
    }

    private static Fail fail(String code, String message) {
        return new Fail(LlmResult.failure(Category.TRANSIENT, code, message, true));
    }

    static Posted post(String url, Map<String, String> headers, Object body, Duration timeout) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(timeout)
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(Json.write(body), StandardCharsets.UTF_8));
        headers.forEach(b::header);
        HttpResponse<String> res;
        try {
            res = CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            return fail("TIMEOUT", "tiempo de espera agotado");
        } catch (IOException e) {
            return fail("CONNECTION", "sin conexión con el proveedor");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fail("INTERRUPTED", "petición interrumpida");
        }
        int status = res.statusCode();
        if (status < 200 || status > 299) return new Fail(byStatus(status));
        try {
            return new Ok(Json.parse(res.body()));
        } catch (Json.JsonException e) {
            return fail("BAD_RESPONSE", "la respuesta no es JSON");
        }
    }

    /** Navega mapas (clave String) y listas (índice Integer); devuelve null si algo falta. */
    static Object at(Object v, Object... path) {
        for (Object k : path) {
            if (k instanceof String s) v = v instanceof Map<?, ?> m ? m.get(s) : null;
            else {
                int i = (Integer) k;
                v = v instanceof List<?> l && i < l.size() ? l.get(i) : null;
            }
        }
        return v;
    }

    static Long count(Object v) {
        return v instanceof Double d && !d.isNaN() && !d.isInfinite() && d >= 0 ? Long.valueOf(d.longValue()) : null;
    }

    static String base(String url) { return url.replaceAll("/+$", ""); }
}
