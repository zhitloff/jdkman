package dev.jdkman.catalog;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import dev.jdkman.fetch.FetchException;

/** Resolves several permanent vendor URLs in parallel with an overall deadline. */
final class AliasCatalogSupport {

    private static final int PARALLELISM = 6;

    private AliasCatalogSupport() {
    }

    static <T> List<T> resolveAll(
            List<Integer> majors, Duration deadline, Resolve<T> resolve) throws IOException {
        ExecutorService pool = Executors.newFixedThreadPool(
                Math.min(PARALLELISM, Math.max(1, majors.size())));
        try {
            ExecutorCompletionService<Optional<T>> completion =
                    new ExecutorCompletionService<>(pool);
            for (Integer major : majors) {
                completion.submit(() -> resolve.resolve(major));
            }
            long end = System.nanoTime() + deadline.toNanos();
            int pending = majors.size();
            List<T> out = new ArrayList<>();
            IOException lastError = null;
            while (pending > 0) {
                long remaining = end - System.nanoTime();
                if (remaining <= 0) {
                    break;
                }
                Future<Optional<T>> future;
                try {
                    future = completion.poll(remaining, TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new FetchException("catalog request interrupted", e, false);
                }
                if (future == null) {
                    break;
                }
                pending--;
                try {
                    future.get().ifPresent(out::add);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new FetchException("catalog request interrupted", e, false);
                } catch (ExecutionException e) {
                    if (e.getCause() instanceof IOException io) {
                        lastError = io;
                    }
                }
            }
            if (out.isEmpty() && lastError != null) {
                throw lastError;
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    interface Resolve<T> {
        Optional<T> resolve(int major) throws IOException;
    }
}
