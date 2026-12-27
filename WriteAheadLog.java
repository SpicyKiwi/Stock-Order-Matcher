import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

public class WriteAheadLog implements AutoCloseable {
    private final Path logPath;
    private final BufferedWriter writer;

    public WriteAheadLog(Path logPath) throws IOException {
        this.logPath = logPath;
        this.writer = Files.newBufferedWriter(
            logPath,
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND
        );
    }

    // Synchronized so concurrent callers write complete, uncorrupted lines
    public synchronized void appendOrder(Order order) {
        try {
            writer.write(String.format("NEW,%d,%s,%s,%d,%d%n",
                order.getOrderId(),
                order.getSymbol(),
                order.getSide().name(),
                order.getPriceTicks(),
                order.getRemainingQty()
            ));
            writer.flush();
        } catch (IOException e) {
            throw new RuntimeException("Failed to write order to WAL", e);
        }
    }

    public synchronized void appendCancel(String symbol, long orderId) {
        try {
            writer.write(String.format("CANCEL,%s,%d%n", symbol, orderId));
            writer.flush();
        } catch (IOException e) {
            throw new RuntimeException("Failed to write cancel to WAL", e);
        }
    }

    public static void replay(Path logPath, MatchingEngine engine) throws IOException {
        if (!Files.exists(logPath)) return;

        List<String> lines = Files.readAllLines(logPath);
        for (String line : lines) {
            if (line.isBlank()) continue;
            String[] parts = line.split(",");
            if ("NEW".equals(parts[0])) {
                long orderId = Long.parseLong(parts[1]);
                String symbol = parts[2];
                Order.Side side = Order.Side.valueOf(parts[3]);
                long priceTicks = Long.parseLong(parts[4]);
                long qty = Long.parseLong(parts[5]);
                engine.submitOrder(new Order(orderId, symbol, side, priceTicks, qty)).join();
            } else if ("CANCEL".equals(parts[0])) {
                String symbol = parts[1];
                long orderId = Long.parseLong(parts[2]);
                engine.cancelOrder(symbol, orderId).join();
            }
        }
    }

    @Override
    public synchronized void close() throws IOException {
        writer.close();
    }
}
