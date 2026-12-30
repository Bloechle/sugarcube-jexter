package sugarcube.jexter.core;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The pieces of a conversion that owe nothing to each other, done side by side: a scan's pages to decode, a book's
 * photographs to resize. One document stays one thread's business (its model is written by nobody else): a piece is
 * given what it needs, gives back bytes, and the conversion's own thread puts them where they belong, in its order.
 *
 * <p>A piece states the pixels it will hold, and all the conversions of the process share one allowance of them, a
 * quarter of the heap: what is bounded for one picture ({@link JxRaster#MAX_PIXELS}) is not undone by eight at once.
 */
public final class JxParallel {

    private JxParallel() {}

    /** How many pieces at most run at once. */
    public static final int WIDTH = Math.max(1, Math.min(16, Runtime.getRuntime().availableProcessors()));

    private static final int BYTES_A_PIXEL = 12;                                   // four samples in, a colour out, its encoding
    private static final int ALLOWANCE = (int) Math.max(1, Math.min(Integer.MAX_VALUE, Runtime.getRuntime().maxMemory() / 4 / BYTES_A_PIXEL / 1000));
    private static final Semaphore PIXELS = new Semaphore(ALLOWANCE, true);        // in thousands
    private static final ThreadPoolExecutor THREADS = new ThreadPoolExecutor(WIDTH, WIDTH, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "jexter-piece");
        t.setDaemon(true);
        return t;
    });
    static { THREADS.allowCoreThreadTimeOut(true); }

    /** {@code piece} begun as soon as a thread and its pixels are free. */
    public static <T> Future<T> begin(long pixels, Callable<T> piece) {
        int held = (int) Math.max(1, Math.min(ALLOWANCE, pixels / 1000));
        return THREADS.submit(() -> {
            PIXELS.acquire(held);
            try { return piece.call(); } finally { PIXELS.release(held); }
        });
    }

    /** What a piece gave. The conversion's thread interrupted meanwhile: it stops as at a {@link JxProgress#checkpoint}. */
    public static <T> T get(Future<T> piece) throws ExecutionException {
        try { return piece.get(); }
        catch (InterruptedException stopped) {
            piece.cancel(true);
            Thread.currentThread().interrupt();
            throw new CancellationException("the conversion was stopped");
        }
    }

    /** Takes what a book's pages gave.
     * @param <T> what a page gives */
    public interface Taker<T> {
        /** The next one, in their order. */
        void take(T made) throws java.io.IOException;
    }

    /** {@code n} pages made side by side and taken in their order, a few ahead: never the whole book in memory. */
    public static <T> void pages(int n, java.util.function.IntFunction<T> page, Taker<T> taker) throws java.io.IOException {
        var ahead = new java.util.ArrayDeque<Future<T>>();
        try {
            for (int i = 0; i < n || !ahead.isEmpty(); ) {
                while (i < n && ahead.size() < 2 * WIDTH) { int p = i++; ahead.add(begin(100_000, () -> page.apply(p))); }
                JxProgress.checkpoint();
                try { taker.take(get(ahead.remove())); }
                catch (ExecutionException e) {
                    if (e.getCause() instanceof RuntimeException r) throw r;
                    if (e.getCause() instanceof Error r) throw r;
                    throw new IllegalStateException(e.getCause());
                }
            }
        } finally { for (Future<T> f : ahead) f.cancel(true); }
    }

    /** What each piece gave, in their order; one that failed gives null. {@code pixels} are each piece's. */
    public static <T> List<T> all(List<Callable<T>> pieces, List<Long> pixels) {
        List<T> out = new ArrayList<>(pieces.size());
        List<Future<T>> begun = new ArrayList<>(pieces.size());
        try {
            for (int i = 0; i < pieces.size(); i++) begun.add(begin(pixels.get(i), pieces.get(i)));
            for (Future<T> f : begun) try { out.add(get(f)); } catch (ExecutionException e) { out.add(null); }
            return out;
        } finally { for (Future<T> f : begun) f.cancel(true); }
    }
}
