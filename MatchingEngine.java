import java.util.List;
import java.util.concurrent.*;

public class MatchingEngine {
    private final ConcurrentHashMap<String, OrderBook> books = new ConcurrentHashMap<>();
    private final ExecutorService[] shards;
    private final WriteAheadLog wal;

    public MatchingEngine(int shardCount) {
        this(shardCount, null);
    }

    public MatchingEngine(int shardCount, WriteAheadLog wal) {
        this.wal = wal;
        this.shards = new ExecutorService[shardCount];
        for (int i = 0; i < shardCount; i++) {
            this.shards[i] = Executors.newSingleThreadExecutor();
        }
    }

    public CompletableFuture<List<Trade>> submitOrder(Order order) {

        if (wal != null) {
            wal.appendOrder(order);
        }

        int shardIdx = Math.floorMod(order.getSymbol().hashCode(), shards.length);
        OrderBook book = books.computeIfAbsent(order.getSymbol(), OrderBook::new);

        return CompletableFuture.supplyAsync(() -> book.processOrder(order), shards[shardIdx]);
    }

    public CompletableFuture<Boolean> cancelOrder(String symbol, long orderId) {

        if (wal != null) {
            wal.appendCancel(symbol, orderId);
        }

        OrderBook book = books.get(symbol);
        if (book == null) {
            return CompletableFuture.completedFuture(false);
        }
        int shardIdx = Math.floorMod(symbol.hashCode(), shards.length);
        return CompletableFuture.supplyAsync(() -> book.cancelOrder(orderId), shards[shardIdx]);
    }

    public void shutdown() {
        for (ExecutorService shard : shards) {
            shard.shutdown();
        }
    }
}
