import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class OrderBookTest {

    public static void main(String[] args) throws Exception {
        testExactMatchAndPricePriority();
        testPartialFillAndFifoTieBreak();
        testLazyCancellationPreventsMatch();
        testCancelNonExistentOrFilledOrderReturnsFalse();
        testConcurrentMatchingEngineEndToEnd();
        testWalCrashRecovery();

        System.out.println("ALL 6 ORDER BOOK TESTS PASSED!");
    }

    private static void testExactMatchAndPricePriority() {
        OrderBook book = new OrderBook("AAPL");

        // Two sellers at different prices: $151.00 and $150.00
        book.processOrder(new Order(1L, "AAPL", Order.Side.SELL, 15100L, 10));
        book.processOrder(new Order(2L, "AAPL", Order.Side.SELL, 15000L, 10));

        // Buyer willing to pay up to $152.00 for 10 shares -> must match cheaper $150.00 ask (Order #2)
        List<Trade> trades = book.processOrder(new Order(3L, "AAPL", Order.Side.BUY, 15200L, 10));

        assertEquals(1, trades.size(), "Expected 1 trade");
        assertEquals(2L, trades.get(0).sellOrderId(), "Should match lowest-priced ask first");
        assertEquals(15000L, trades.get(0).executionPriceTicks(), "Should execute at resting ask price");
        assertEquals(10L, trades.get(0).quantity(), "Should fill all 10 shares");
    }

    private static void testPartialFillAndFifoTieBreak() {
        OrderBook book = new OrderBook("NVDA");

        // Two sellers at the EXACT SAME price ($200.00): Order #1 arrives first, Order #2 second
        book.processOrder(new Order(1L, "NVDA", Order.Side.SELL, 20000L, 10));
        book.processOrder(new Order(2L, "NVDA", Order.Side.SELL, 20000L, 10));

        // Buyer wants 15 shares -> should completely fill Order #1 (10) and partially fill Order #2 (5)
        List<Trade> trades = book.processOrder(new Order(3L, "NVDA", Order.Side.BUY, 20000L, 15));

        assertEquals(2, trades.size(), "Expected 2 trades");
        assertEquals(1L, trades.get(0).sellOrderId(), "FIFO: older order #1 must match first");
        assertEquals(10L, trades.get(0).quantity(), "Order #1 should fill 10 shares");
        assertEquals(2L, trades.get(1).sellOrderId(), "FIFO: newer order #2 must match second");
        assertEquals(5L, trades.get(1).quantity(), "Order #2 should fill remaining 5 shares");
    }

    private static void testLazyCancellationPreventsMatch() {
        OrderBook book = new OrderBook("MSFT");

        // Resting sell order at $300.00
        book.processOrder(new Order(10L, "MSFT", Order.Side.SELL, 30000L, 20));

        // Cancel Order #10 in O(1)
        boolean canceled = book.cancelOrder(10L);
        assertTrue(canceled, "Expected cancelOrder to return true for active resting order");

        // Incoming buy at $300.00 should NOT match the tombstoned order
        List<Trade> trades = book.processOrder(new Order(11L, "MSFT", Order.Side.BUY, 30000L, 20));
        assertEquals(0, trades.size(), "Canceled order must be skipped and produce 0 trades");
    }

    private static void testCancelNonExistentOrFilledOrderReturnsFalse() {
        OrderBook book = new OrderBook("TSLA");

        book.processOrder(new Order(1L, "TSLA", Order.Side.SELL, 25000L, 10));
        book.processOrder(new Order(2L, "TSLA", Order.Side.BUY, 25000L, 10)); // Fully fills Order #1

        assertFalse(book.cancelOrder(1L), "Already-filled order cannot be canceled");
        assertFalse(book.cancelOrder(999L), "Non-existent order ID must return false");
    }

    private static void testConcurrentMatchingEngineEndToEnd() throws Exception {
        MatchingEngine engine = new MatchingEngine(2);
        try {
            engine.submitOrder(new Order(1L, "COIN", Order.Side.SELL, 18000L, 50)).join();
            boolean canceled = engine.cancelOrder("COIN", 1L).join();
            assertTrue(canceled, "Concurrent cancel via MatchingEngine should succeed");

            List<Trade> trades = engine.submitOrder(new Order(2L, "COIN", Order.Side.BUY, 18000L, 50)).join();
            assertEquals(0, trades.size(), "No trades should execute against canceled order");
        } finally {
            engine.shutdown();
        }
    }

    private static void testWalCrashRecovery() throws Exception {
        Path tempWal = Files.createTempFile("order-matcher-wal", ".log");
        try {
            // 1. Run primary engine with WAL enabled
            try (WriteAheadLog wal = new WriteAheadLog(tempWal)) {
                MatchingEngine primary = new MatchingEngine(2, wal);
                primary.submitOrder(new Order(101L, "AAPL", Order.Side.SELL, 15000L, 30)).join();
                primary.submitOrder(new Order(102L, "AAPL", Order.Side.SELL, 15100L, 40)).join();
                primary.cancelOrder("AAPL", 101L).join(); // Order 101 canceled; Order 102 remains active
                primary.shutdown();
            }

            // 2. Simulate crash -> spin up brand-new engine and replay WAL (no WAL attached during replay)
            MatchingEngine recovered = new MatchingEngine(2);
            try {
                WriteAheadLog.replay(tempWal, recovered);

                // 3. Submit incoming BUY @ $152 -> must skip canceled #101 and match #102 @ $151
                List<Trade> trades = recovered.submitOrder(new Order(103L, "AAPL", Order.Side.BUY, 15200L, 25)).join();
                assertEquals(1, trades.size(), "Recovered book should match active order #102");
                assertEquals(102L, trades.get(0).sellOrderId(), "Canceled order #101 must remain canceled after replay");
                assertEquals(15100L, trades.get(0).executionPriceTicks(), "Should execute at #102's price");
                assertEquals(25L, trades.get(0).quantity(), "Should fill 25 shares");
            } finally {
                recovered.shutdown();
            }
        } finally {
            Files.deleteIfExists(tempWal);
        }
    }

    // --- Lightweight assertion helpers ---
    private static void assertEquals(long expected, long actual, String msg) {
        if (expected != actual) {
            throw new AssertionError(msg + " | Expected: " + expected + ", Actual: " + actual);
        }
    }

    private static void assertTrue(boolean condition, String msg) {
        if (!condition) {
            throw new AssertionError(msg);
        }
    }

    private static void assertFalse(boolean condition, String msg) {
        if (condition) {
            throw new AssertionError(msg);
        }
    }
}
