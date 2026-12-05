package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * {@link HttpClient#send} with an idle timeout on the response body. {@link HttpRequest#timeout()} ends once the
 * response headers arrive, so a transfer that stops afterwards would wait forever; this cancels an attempt after
 * {@code idle} without body data and tries again, up to {@code attempts} times. {@link #download} also asks again,
 * after a short wait, when the server answers with a status that often passes ({@link #PASSING_STATUSES}).
 *
 * <p>Thread: any; blocks the calling thread like {@link HttpClient#send}.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class IdleTimeoutDownload {

    /** How long a response body may send no data before the attempt is given up. */
    public static final Duration IDLE = Duration.ofSeconds(60);

    /** How many times a request whose body stalls is sent. */
    public static final int ATTEMPTS = 3;

    /**
     * Statuses a file server may answer for a short while about a file it does have, so {@link #download} asks
     * again: {@code 404} (Forge's Maven answered it for a jar for a few minutes while the jar's {@code .pom}
     * answered {@code 200}, 2.3.2 release check), a request timeout, rate limiting and server errors.
     */
    public static final Set<Integer> PASSING_STATUSES = Set.of(404, 408, 429, 500, 502, 503, 504);

    /** The waits before {@link #download} asks again after a status in {@link #PASSING_STATUSES}, 17 seconds in all. */
    public static final List<Duration> STATUS_RETRY_DELAYS =
            List.of(Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofSeconds(10));

    // Sentinel: response headers not received yet, so only HttpRequest.timeout() applies.
    private static final long NOT_STARTED = Long.MIN_VALUE;

    private IdleTimeoutDownload() {}

    /** {@link #send(HttpClient, HttpRequest, HttpResponse.BodyHandler, Duration, int)} with {@link #IDLE} and {@link #ATTEMPTS}. */
    public static <T> HttpResponse<T> send(HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        return send(client, request, handler, IDLE, ATTEMPTS);
    }

    /**
     * Sends {@code request} and returns its response with any status code, as {@link HttpClient#send} does.
     *
     * @throws HttpTimeoutException when every attempt's body stalled for {@code idle}, or the headers did not arrive
     *     within the request's own timeout
     * @throws IOException when the request fails otherwise
     */
    public static <T> HttpResponse<T> send(
            HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler, Duration idle, int attempts)
            throws IOException, InterruptedException {
        if (attempts < 1 || idle.isNegative() || idle.isZero()) {
            throw new IllegalArgumentException("attempts " + attempts + ", idle " + idle);
        }
        for (int attempt = 1; ; attempt++) {
            try {
                return once(client, request, handler, idle);
            } catch (BodyStalledException stalled) {
                if (attempt == attempts) {
                    throw new HttpTimeoutException(String.format(
                            Locale.ROOT,
                            "download from %s failed because the server stopped sending data for %s seconds across all %s attempts",
                            request.uri(),
                            idle.toSeconds(),
                            attempts));
                }
            }
        }
    }

    /**
     * {@link #download(HttpClient, HttpRequest, HttpResponse.BodyHandler, Duration, int, List)} with {@link #IDLE},
     * {@link #ATTEMPTS} and {@link #STATUS_RETRY_DELAYS}.
     */
    public static <T> HttpResponse<T> download(
            HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        return download(client, request, handler, IDLE, ATTEMPTS, STATUS_RETRY_DELAYS);
    }

    /**
     * As {@link #send(HttpClient, HttpRequest, HttpResponse.BodyHandler, Duration, int)}, but a response whose status
     * is in {@link #PASSING_STATUSES} is asked for again after each wait in {@code statusDelays} in turn. Returns the
     * first response with another status, or the last response once the waits run out, so the caller still decides
     * what a status means. Use it for files that are known to exist, such as pinned releases.
     *
     * @throws HttpTimeoutException as {@code send} does, for any of the requests
     * @throws IOException when a request fails otherwise
     */
    public static <T> HttpResponse<T> download(
            HttpClient client,
            HttpRequest request,
            HttpResponse.BodyHandler<T> handler,
            Duration idle,
            int attempts,
            List<Duration> statusDelays)
            throws IOException, InterruptedException {
        HttpResponse<T> response = send(client, request, handler, idle, attempts);
        for (Duration delay : statusDelays) {
            if (!PASSING_STATUSES.contains(response.statusCode())) {
                return response;
            }
            Thread.sleep(delay);
            response = send(client, request, handler, idle, attempts);
        }
        return response;
    }

    /**
     * A body handler that writes the response to {@code file}, emptying it first, so an attempt sent again after a stall
     * leaves nothing of the earlier one ({@link HttpResponse.BodyHandlers#ofFile(Path)} does not truncate).
     */
    public static HttpResponse.BodyHandler<Path> fileBody(Path file) {
        return HttpResponse.BodyHandlers.ofFile(
                file, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    private static <T> HttpResponse<T> once(
            HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler, Duration idle)
            throws IOException, InterruptedException {
        AtomicLong lastData = new AtomicLong(NOT_STARTED);
        CompletableFuture<HttpResponse<T>> future = client.sendAsync(request, info -> {
            lastData.set(System.nanoTime());
            return new ProgressSubscriber<>(handler.apply(info), lastData);
        });
        long poll = Math.clamp(idle.toMillis() / 4, 10, 1000);
        try {
            while (true) {
                try {
                    return future.get(poll, TimeUnit.MILLISECONDS);
                } catch (TimeoutException waiting) {
                    long last = lastData.get();
                    if (last != NOT_STARTED && System.nanoTime() - last > idle.toNanos()) {
                        // Since JDK 16, cancelling sendAsync's future aborts the exchange and closes the body
                        // subscriber.
                        future.cancel(true);
                        throw new BodyStalledException();
                    }
                }
            }
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IOException(cause);
        } catch (InterruptedException interrupted) {
            future.cancel(true);
            throw interrupted;
        }
    }

    /** One attempt's body sent no data for the idle time. */
    private static final class BodyStalledException extends HttpTimeoutException {
        private static final long serialVersionUID = 1L;

        BodyStalledException() {
            super("body stalled");
        }
    }

    /** Records when body data last arrived, passing everything to {@code body}. */
    private record ProgressSubscriber<T>(HttpResponse.BodySubscriber<T> body, AtomicLong lastData)
            implements HttpResponse.BodySubscriber<T> {

        @Override
        public CompletionStage<T> getBody() {
            return body.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            body.onSubscribe(subscription);
        }

        @Override
        public void onNext(List<ByteBuffer> item) {
            lastData.set(System.nanoTime());
            body.onNext(item);
        }

        @Override
        public void onError(Throwable throwable) {
            body.onError(throwable);
        }

        @Override
        public void onComplete() {
            body.onComplete();
        }
    }
}
