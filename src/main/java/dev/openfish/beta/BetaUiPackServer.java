package dev.openfish.beta;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

/** Small read-only HTTP server for the generated beta UI pack. */
final class BetaUiPackServer {
    private final String fileName;
    private HttpServer server;
    private int port = -1;

    BetaUiPackServer(String fileName) {
        this.fileName = fileName;
    }

    boolean start(int requestedPort, byte[] bytes) {
        stop();
        try {
            HttpServer created = HttpServer.create(new InetSocketAddress(requestedPort), 0);
            created.createContext("/" + fileName, exchange -> {
                if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    exchange.close();
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type", "application/zip");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            created.setExecutor(Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "OpenFish-BetaUI-Pack");
                thread.setDaemon(true);
                return thread;
            }));
            created.start();
            server = created;
            port = requestedPort;
            return true;
        } catch (IOException exception) {
            server = null;
            port = -1;
            return false;
        }
    }

    void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        port = -1;
    }

    boolean running() {
        return server != null;
    }

    int port() {
        return port;
    }

    String fileName() {
        return fileName;
    }
}
