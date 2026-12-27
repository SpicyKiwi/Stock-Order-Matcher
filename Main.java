import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

public class Main {

    private static final String[] SYMBOLS = {"AAPL", "MSFT", "GOOG", "AMZN", "NVDA", "META", "TSLA", "JPM", "COIN", "SQ"};

    public static void main(String[] args) throws Exception {
        MatchingEngine engine = new MatchingEngine(4);

        // 1. JVM Warmup (20k orders) so C2 JIT compilation stablizes
        runBatch(engine, 20_000, false);

        // 2. Benchmark run (100k orders)
        long [] latenciesNanos = runBatch(engine, 100_000, true);
        Arrays.sort(latenciesNanos);

        System.out.printf("Processed 100,000 orders:%n");
        System.out.printf("p50 Latency: %.2f ms%n", latenciesNanos[50_000] / 1_000_000.0);
        System.out.printf("p95 Latency: %.2f ms%n", latenciesNanos[95_000] / 1_000_000.0);
        System.out.printf("p99 Latency: %.2f ms%n", latenciesNanos[99_000] / 1_000_000.0);

        engine.shutdown();
    }

    private static long[] runBatch(MatchingEngine engine, int count, boolean recordMetrics) throws Exception {
        long[] latencies = recordMetrics ? new long[count] : new long[0];
        List<CompletableFuture<Void>> futures = new ArrayList<>(count);
        AtomicLong tradeCounter = new AtomicLong();

        for (int i = 0; i < count; i++) {
            final int idx = i;
            ThreadLocalRandom rand = ThreadLocalRandom.current();
            String symbol = SYMBOLS[rand.nextInt(SYMBOLS.length)];
            Order.Side side = rand.nextBoolean() ? Order.Side.BUY : Order.Side.SELL;
            long price = 15000L + rand.nextInt(-50, 51);
            long qty = rand.nextInt(1, 101);

            long start = System.nanoTime();
            Order order = new Order(i, symbol, side, price, qty);

            CompletableFuture<Void> f = engine.submitOrder(order).thenAccept(trades -> {
                if (recordMetrics) {
                    latencies[idx] = System.nanoTime() - start;
                }
                tradeCounter.addAndGet(trades.size());
            });
            futures.add(f);
        }

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        if (recordMetrics) {
            System.out.println("Total Trades Executed: " + tradeCounter.get());
        }
        
        return latencies;
    }

}