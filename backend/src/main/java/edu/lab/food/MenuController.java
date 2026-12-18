package edu.lab.food;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class MenuController {
  private static final Logger log = LoggerFactory.getLogger(MenuController.class);
  private final ObjectMapper objectMapper = new ObjectMapper();

  @Autowired(required = false)
  private JdbcTemplate jdbcTemplate;

  private volatile boolean schemaInitialized = false;

  private final List<Map<String, Object>> menu = new CopyOnWriteArrayList<>(List.of(
      Map.of("id", 1, "name", "Margherita Pizza", "price", 249),
      Map.of("id", 2, "name", "Veg Burger", "price", 129),
      Map.of("id", 3, "name", "Pasta Alfredo", "price", 199)));

  private final List<Map<String, Object>> fallbackOrders = new CopyOnWriteArrayList<>();

  private void ensureOrdersTable() {
    if (jdbcTemplate == null || schemaInitialized) {
      return;
    }
    synchronized (this) {
      if (schemaInitialized) {
        return;
      }
      jdbcTemplate.execute(
          "CREATE TABLE IF NOT EXISTS demo_orders ("
              + "id BIGINT AUTO_INCREMENT PRIMARY KEY, "
              + "order_id VARCHAR(64) NOT NULL, "
              + "items_json TEXT NOT NULL, "
              + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
      schemaInitialized = true;
    }
  }

  @GetMapping("/menu")
  public List<Map<String, Object>> menu() {
    return menu;
  }

  @GetMapping("/orders")
  public List<Map<String, Object>> orders() {
    if (jdbcTemplate != null) {
      try {
        ensureOrdersTable();
        return jdbcTemplate.query(
            "SELECT order_id, items_json, created_at FROM demo_orders ORDER BY id DESC LIMIT 50",
            (rs, rowNum) -> Map.of(
                "orderId", rs.getString("order_id"),
                "items", rs.getString("items_json"),
                "createdAt", String.valueOf(rs.getTimestamp("created_at"))));
      } catch (Exception ex) {
        log.warn("Could not read orders from MySQL, falling back to in-memory list: {}", ex.getMessage());
      }
    }
    return fallbackOrders;
  }

  @PostMapping("/orders")
  public Map<String, Object> order(@RequestBody Map<String, Object> body) {
    String orderId = "FOOD-" + System.currentTimeMillis();
    Object items = body.getOrDefault("items", List.of());
    Map<String, Object> response = Map.of(
        "message", "Demo order received",
        "orderId", orderId,
        "items", items);

    if (jdbcTemplate != null) {
      try {
        ensureOrdersTable();
        String itemsJson = objectMapper.writeValueAsString(items);
        jdbcTemplate.update(
            "INSERT INTO demo_orders (order_id, items_json) VALUES (?, ?)",
            orderId,
            itemsJson);
      } catch (Exception ex) {
        log.warn("Could not persist order {} to MySQL: {}", orderId, ex.getMessage());
        fallbackOrders.add(response);
      }
    } else {
      fallbackOrders.add(response);
    }

    return response;
  }

  @GetMapping("/health")
  public Map<String, String> health() {
    return Map.of("status", "ok");
  }

  @GetMapping("/simulate-latency")
  public Map<String, Object> simulateLatency(@RequestParam(defaultValue = "1500") long delayMs)
      throws InterruptedException {
    long bounded = Math.max(0, Math.min(delayMs, 5000));
    Thread.sleep(bounded);
    return Map.of("status", "ok", "simulatedDelayMs", bounded);
  }
}

@RestController
class HealthController {
  @GetMapping("/health")
  public Map<String, String> health() {
    return Map.of("status", "ok");
  }

  @GetMapping("/simulate-latency")
  public Map<String, Object> simulateLatency(@RequestParam(defaultValue = "1500") long delayMs)
      throws InterruptedException {
    long bounded = Math.max(0, Math.min(delayMs, 5000));
    Thread.sleep(bounded);
    return Map.of("status", "ok", "simulatedDelayMs", bounded);
  }
}
