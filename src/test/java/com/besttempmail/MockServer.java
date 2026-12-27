package com.besttempmail;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.function.Function;

/** A tiny HTTP server for tests, JDK only. Records every request. */
final class MockServer implements AutoCloseable {
    static final class Req {
        final String method;
        final String path;
        final Map<String, String> query;
        final Map<String, String> headers;
        final String body;

        Req(String method, String path, Map<String, String> query, Map<String, String> headers, String body) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.headers = headers;
            this.body = body;
        }

        Map<String, Object> json() {
            return Json.parseObject(body);
        }
    }

    static final class Reply {
        final int status;
        final Map<String, String> headers = new LinkedHashMap<>();
        final byte[] body;

        Reply(int status, String body) {
            this.status = status;
            this.body = body.getBytes(StandardCharsets.UTF_8);
        }

        Reply header(String k, String v) {
            headers.put(k, v);
            return this;
        }
    }

    static Reply json(int status, String body) {
        return new Reply(status, body).header("Content-Type", "application/json");
    }

    private final HttpServer server;
    final List<Req> requests = Collections.synchronizedList(new ArrayList<>());

    MockServer(Function<Req, Reply> handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", ex -> {
            URI uri = ex.getRequestURI();
            Map<String, String> q = new LinkedHashMap<>();
            if (uri.getRawQuery() != null) {
                for (String p : uri.getRawQuery().split("&")) {
                    String[] kv = p.split("=", 2);
                    q.put(dec(kv[0]), kv.length > 1 ? dec(kv[1]) : "");
                }
            }
            Map<String, String> h = new LinkedHashMap<>();
            ex.getRequestHeaders().forEach((k, v) -> h.put(k.toLowerCase(), v.get(0)));
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Req req = new Req(ex.getRequestMethod(), uri.getRawPath(), q, h, body);
            requests.add(req);
            Reply r = handler.apply(req);
            r.headers.forEach((k, v) -> ex.getResponseHeaders().add(k, v));
            ex.sendResponseHeaders(r.status, r.body.length == 0 ? -1 : r.body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(r.body);
            }
        });
        server.start();
    }

    private static String dec(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    List<Req> reqs() {
        synchronized (requests) {
            return new ArrayList<>(requests);
        }
    }

    long waited() {
        return reqs().stream().filter(r -> r.path.endsWith("/wait")).count();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
