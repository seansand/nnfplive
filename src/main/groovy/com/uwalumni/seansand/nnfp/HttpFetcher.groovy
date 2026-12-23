package com.uwalumni.seansand.nnfp

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration

class HttpFetcher {

    static class HttpResult {
        int responseCode
        String text
        byte[] bytes
    }

    private final HttpClient client

    HttpFetcher() {
        this.client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .build()
    }

    HttpResult get(String urlString, Map<String, String> headers = [:]) {
        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(URI.create(urlString))
                .timeout(Duration.ofSeconds(15))
                .GET()

        headers.each { String key, String value ->
            reqBuilder.header(key, value)
        }

        HttpResponse<byte[]> resp = client.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofByteArray())
        byte[] body = resp.body() ?: new byte[0]
        return new HttpResult(
                responseCode: resp.statusCode(),
                bytes: body,
                text: new String(body, StandardCharsets.UTF_8)
        )
    }

    String getText(String urlString, Map<String, String> headers = [:]) {
        HttpResult res = get(urlString, headers)
        if (res.responseCode < 200 || res.responseCode >= 300) {
            throw new IOException("HTTP ${res.responseCode} fetching ${urlString}")
        }
        return res.text
    }

    byte[] getBytes(String urlString, Map<String, String> headers = [:]) {
        HttpResult res = get(urlString, headers)
        if (res.responseCode < 200 || res.responseCode >= 300) {
            throw new IOException("HTTP ${res.responseCode} fetching ${urlString}")
        }
        return res.bytes
    }
}
