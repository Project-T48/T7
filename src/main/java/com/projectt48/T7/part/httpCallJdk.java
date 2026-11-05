/*
 *
 */
package com.projectt48.T7.part;

import com.projectt48.T7.interfaces.httpCall;
import org.jspecify.annotations.Nullable;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.StringJoiner;

/**
 * L'implémentation de secours, sur le client HTTP du JDK. Zéro dépendance.
 *
 * <p><strong>Ne fonctionne pas sur Android</strong> : {@code java.net.http} est une API Java SE que
 * le SDK Android n'embarque pas. Une application Android doit fournir sa propre implémentation
 * d'{@link httpCall} — avec OkHttp, qu'elle a déjà. C'est précisément pour cela que le transport
 * est une interface.
 */
public final class httpCallJdk implements httpCall {

    private final HttpClient client;
    private final Duration readTimeout;

    public httpCallJdk() {
        this(Duration.ofSeconds(20), Duration.ofMinutes(2));
    }

    public httpCallJdk(Duration connectTimeout, Duration readTimeout) {
        this.client = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        this.readTimeout = readTimeout;
    }

    @Override
    public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
        try {
            final HttpRequest.Builder request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(readTimeout)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(encodeForm(form), StandardCharsets.UTF_8));

            headers.forEach(request::header);

            final HttpResponse<String> response =
                    client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new httpResponse(response.statusCode(), response.body());

        } catch (InterruptedException e) {
            // on ne mange pas une interruption : le thread appelant doit pouvoir s'arrêter
            Thread.currentThread().interrupt();
            return httpResponse.networkError();
        } catch (Exception e) {
            return httpResponse.networkError();
        }
    }

    @Override
    public httpResponse request(String method, String url, Map<String, String> headers, @Nullable String jsonBody) {
        try {
            final HttpRequest.Builder request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(readTimeout)
                    .header("Accept", "application/json, application/problem+json");
            if (jsonBody != null) request.header("Content-Type", "application/json");
            headers.forEach(request::header);
            request.method(method, jsonBody == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));

            final HttpResponse<String> response =
                    client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new httpResponse(response.statusCode(), response.body());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return httpResponse.networkError();
        } catch (Exception e) {
            return httpResponse.networkError();
        }
    }

    private static String encodeForm(Map<String, String> form) {
        final StringJoiner body = new StringJoiner("&");
        for (Map.Entry<String, String> field : form.entrySet()) {
            body.add(urlEncode(field.getKey()) + "=" + urlEncode(field.getValue()));
        }
        return body.toString();
    }

    /**
     * Encodage URL en UTF-8. La forme {@code encode(String, String)}, et non {@code encode(String, Charset)} :
     * cette dernière est API 33 côté Android. UTF-8 est garanti sur toute plateforme, l'exception
     * vérifiée ne se produit donc pas.
     */
    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
