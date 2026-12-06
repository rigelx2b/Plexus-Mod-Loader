package dev.plexusmodloader.installer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IdleTimeoutDownloadTest {

    private static final Duration IDLE = Duration.ofMillis(500);
    private static final byte[] BODY = new byte[100];

    private static final List<Duration> SHORT_WAITS = List.of(Duration.ofMillis(10), Duration.ofMillis(10));
    private static final byte[] SHORT = new byte[BODY.length / 2];

    static {
        Arrays.fill(BODY, (byte) 7);
        Arrays.fill(SHORT, (byte) 9);
    }

    @TempDir
    Path folder;

    private HttpServer server;
    private ExecutorService executor;
    private HttpClient client;
    private final AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable);
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(executor);
        server.createContext("/stalls", exchange -> {
            requests.incrementAndGet();
            stall(exchange);
        });
        server.createContext("/slow", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(200, BODY.length);
            try (OutputStream out = exchange.getResponseBody()) {
                for (int i = 0; i < BODY.length; i += 10) {
                    out.write(BODY, i, 10);
                    out.flush();
                    pause(Duration.ofMillis(150));
                }
            }
        });
        server.createContext("/stallsOnce", exchange -> {
            if (requests.incrementAndGet() == 1) {
                stall(exchange);
                return;
            }
            exchange.sendResponseHeaders(200, BODY.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(BODY);
            }
        });
        server.createContext("/stallsOnceThenShort", exchange -> {
            if (requests.incrementAndGet() == 1) {
                stall(exchange);
                return;
            }
            exchange.sendResponseHeaders(200, SHORT.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(SHORT);
            }
        });
        server.createContext("/missingOnce", exchange -> {
            if (requests.incrementAndGet() == 1) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(200, BODY.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(BODY);
            }
        });
        server.createContext("/missing", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.createContext("/forbidden", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(403, -1);
            exchange.close();
        });
        server.start();
        client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void aBodyThatStopsArrivingFailsInsteadOfWaitingForever() {
        Path target = folder.resolve("stalled.jar");
        HttpTimeoutException thrown = assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> assertThrows(
                        HttpTimeoutException.class,
                        () -> IdleTimeoutDownload.send(
                                client, request("/stalls"), HttpResponse.BodyHandlers.ofFile(target), IDLE, 2)));
        assertEquals(2, requests.get(), thrown.getMessage());
    }

    @Test
    void aSlowBodyThatKeepsArrivingCompletes() throws Exception {
        Path target = folder.resolve("slow.jar");
        HttpResponse<Path> response = assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> IdleTimeoutDownload.send(
                        client, request("/slow"), HttpResponse.BodyHandlers.ofFile(target), IDLE, 1));
        assertEquals(200, response.statusCode());
        assertArrayEquals(BODY, Files.readAllBytes(target));
    }

    @Test
    void aStalledAttemptIsTriedAgain() throws Exception {
        HttpResponse<byte[]> response = assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> IdleTimeoutDownload.send(
                        client, request("/stallsOnce"), HttpResponse.BodyHandlers.ofByteArray(), IDLE, 3));
        assertEquals(200, response.statusCode());
        assertArrayEquals(BODY, response.body());
        assertEquals(2, requests.get());
    }

    @Test
    void aFileWrittenAgainAfterAStallHasOnlyTheLastAttemptsBody() throws Exception {
        Path target = folder.resolve("retried.json");
        HttpResponse<Path> response = assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> IdleTimeoutDownload.send(
                        client, request("/stallsOnceThenShort"), IdleTimeoutDownload.fileBody(target), IDLE, 3));
        assertEquals(200, response.statusCode());
        assertArrayEquals(SHORT, Files.readAllBytes(target));
        assertEquals(2, requests.get());
    }

    @Test
    void aFileMissingForAMomentIsAskedForAgain() throws Exception {
        Path target = folder.resolve("mirrored.jar");
        HttpResponse<Path> response = assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> IdleTimeoutDownload.download(
                        client, request("/missingOnce"), IdleTimeoutDownload.fileBody(target), IDLE, 1, SHORT_WAITS));
        assertEquals(200, response.statusCode());
        assertArrayEquals(BODY, Files.readAllBytes(target));
        assertEquals(2, requests.get());
    }

    @Test
    void aStatusThatStaysIsReturnedOnceTheWaitsRunOut() throws Exception {
        HttpResponse<byte[]> response = assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> IdleTimeoutDownload.download(
                        client, request("/missing"), HttpResponse.BodyHandlers.ofByteArray(), IDLE, 1, SHORT_WAITS));
        assertEquals(404, response.statusCode());
        assertEquals(1 + SHORT_WAITS.size(), requests.get());
    }

    @Test
    void aStatusThatDoesNotPassIsNotAskedForAgain() throws Exception {
        HttpResponse<byte[]> response = assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> IdleTimeoutDownload.download(
                        client, request("/forbidden"), HttpResponse.BodyHandlers.ofByteArray(), IDLE, 1, SHORT_WAITS));
        assertEquals(403, response.statusCode());
        assertEquals(1, requests.get());
    }

    @Test
    void sendDoesNotAskAgainForAMissingFile() throws Exception {
        HttpResponse<byte[]> response =
                IdleTimeoutDownload.send(client, request("/missing"), HttpResponse.BodyHandlers.ofByteArray(), IDLE, 2);
        assertEquals(404, response.statusCode());
        assertEquals(1, requests.get());
    }

    /**
     * A plain socket that sends headers and part of the body, then neither sends nor closes: the attempt is given up and
     * the client closes the connection, so the server sees it end instead of holding it open.
     */
    @Test
    void aConnectionThatStopsSendingIsClosedByTheClient() throws Exception {
        CountDownLatch closedByClient = new CountDownLatch(1);
        AtomicInteger connections = new AtomicInteger();
        try (ServerSocket socketServer = new ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress())) {
            Thread acceptor = new Thread(() -> {
                while (!socketServer.isClosed()) {
                    Socket socket;
                    try {
                        socket = socketServer.accept();
                    } catch (IOException closed) {
                        return;
                    }
                    connections.incrementAndGet();
                    executor.execute(() -> holdOpen(socket, closedByClient));
                }
            });
            acceptor.setDaemon(true);
            acceptor.start();
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create("http://127.0.0.1:" + socketServer.getLocalPort() + "/held"))
                    .timeout(Duration.ofSeconds(10))
                    .build();

            assertTimeoutPreemptively(
                    Duration.ofSeconds(20),
                    () -> assertThrows(
                            HttpTimeoutException.class,
                            () -> IdleTimeoutDownload.download(
                                    client, request, HttpResponse.BodyHandlers.ofByteArray(), IDLE, 1, SHORT_WAITS)));
            assertEquals(1, connections.get(), "a stalled body is not a status to ask again for");
            assertTrue(closedByClient.await(10, TimeUnit.SECONDS), "the client closed the stalled connection");
        }
    }

    private static void holdOpen(Socket socket, CountDownLatch closedByClient) {
        boolean sent = false;
        try (socket) {
            InputStream in = socket.getInputStream();
            // The request's headers end with an empty line.
            StringBuilder head = new StringBuilder();
            while (!head.toString().endsWith("\r\n\r\n")) {
                int read = in.read();
                if (read < 0) {
                    return;
                }
                head.append((char) read);
            }
            OutputStream out = socket.getOutputStream();
            out.write("HTTP/1.1 200 OK\r\nContent-Length: 1000000\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            out.write(BODY);
            out.flush();
            sent = true;
            // Nothing more is sent; a read ends (-1 or a reset) once the client closes its side.
            in.read();
            closedByClient.countDown();
        } catch (IOException reset) {
            if (sent) {
                closedByClient.countDown();
            }
        }
    }

    private HttpRequest request(String path) {
        return HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path))
                .timeout(Duration.ofSeconds(10))
                .build();
    }

    private static void stall(HttpExchange exchange) throws IOException {
        exchange.sendResponseHeaders(200, 1_000_000);
        OutputStream out = exchange.getResponseBody();
        out.write(BODY);
        out.flush();
        pause(Duration.ofSeconds(30));
        exchange.close();
    }

    private static void pause(Duration duration) {
        try {
            // Thread.sleep(Duration) is Java 19; installerJava17Test compiles these tests for Java 17.
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
