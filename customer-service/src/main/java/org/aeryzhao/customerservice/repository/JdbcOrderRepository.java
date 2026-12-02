package org.aeryzhao.customerservice.repository;

import org.aeryzhao.customerservice.db.SchemaInitializer;
import org.aeryzhao.customerservice.model.Order;
import org.aeryzhao.customerservice.model.OrderItem;
import org.aeryzhao.customerservice.model.Shipment;
import org.aeryzhao.customerservice.model.TrackingEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 订单与物流的 PostgreSQL 实现：订单与明细分两张表，运单与轨迹分两张表，读取时组装成聚合对象。
 */
@Repository
public class JdbcOrderRepository implements OrderRepository {

    private static final String ORDER_COLUMNS = """
            order_no, customer_name, phone, total_amount, status, pay_method,
            invoice_type, created_at, delivered_at, tracking_no
            """;

    private static final String ITEM_COLUMNS = "sku, name, category, price, qty";

    private static final RowMapper<OrderRow> ORDER_ROW_MAPPER = (rs, rowNum) -> new OrderRow(
            rs.getString("order_no"),
            rs.getString("customer_name"),
            rs.getString("phone"),
            rs.getBigDecimal("total_amount"),
            rs.getString("status"),
            rs.getString("pay_method"),
            rs.getString("invoice_type"),
            rs.getString("created_at"),
            rs.getString("delivered_at"),
            rs.getString("tracking_no"));

    private static final RowMapper<OrderItem> ITEM_ROW_MAPPER = (rs, rowNum) -> new OrderItem(
            rs.getString("sku"),
            rs.getString("name"),
            rs.getString("category"),
            rs.getBigDecimal("price"),
            rs.getInt("qty"));

    private final JdbcTemplate jdbcTemplate;

    public JdbcOrderRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Order> findAll() {
        return assemble(jdbcTemplate.query(
                "SELECT " + ORDER_COLUMNS + " FROM " + SchemaInitializer.ORDER_TABLE + " ORDER BY order_no",
                ORDER_ROW_MAPPER), null);
    }

    @Override
    public Optional<Order> findByOrderNo(String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            return Optional.empty();
        }
        String normalized = orderNo.trim().toUpperCase(Locale.ROOT);
        return assemble(jdbcTemplate.query(
                "SELECT " + ORDER_COLUMNS + " FROM " + SchemaInitializer.ORDER_TABLE + " WHERE order_no = ?",
                ORDER_ROW_MAPPER, normalized), normalized).stream().findFirst();
    }

    @Override
    public List<Order> findByPhoneSuffix(String suffix) {
        if (suffix == null || suffix.isBlank()) {
            return List.of();
        }
        return assemble(jdbcTemplate.query(
                "SELECT " + ORDER_COLUMNS + " FROM " + SchemaInitializer.ORDER_TABLE
                        + " WHERE phone LIKE ? ORDER BY order_no",
                ORDER_ROW_MAPPER, "%" + suffix.trim()), null);
    }

    @Override
    public int count() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + SchemaInitializer.ORDER_TABLE, Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<Shipment> findShipment(String trackingNo) {
        if (trackingNo == null || trackingNo.isBlank()) {
            return Optional.empty();
        }
        return findShipments(" WHERE tracking_no = ?", trackingNo.trim()).stream().findFirst();
    }

    @Override
    public int countShipments() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + SchemaInitializer.SHIPMENT_TABLE, Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public void saveAll(List<Order> orders) {
        if (orders == null || orders.isEmpty()) {
            return;
        }
        String orderSql = """
                INSERT INTO %s (order_no, customer_name, phone, total_amount, status, pay_method,
                                invoice_type, created_at, delivered_at, tracking_no)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (order_no) DO UPDATE SET
                    customer_name = EXCLUDED.customer_name,
                    phone = EXCLUDED.phone,
                    total_amount = EXCLUDED.total_amount,
                    status = EXCLUDED.status,
                    pay_method = EXCLUDED.pay_method,
                    invoice_type = EXCLUDED.invoice_type,
                    created_at = EXCLUDED.created_at,
                    delivered_at = EXCLUDED.delivered_at,
                    tracking_no = EXCLUDED.tracking_no
                """.formatted(SchemaInitializer.ORDER_TABLE);
        String deleteItems = "DELETE FROM " + SchemaInitializer.ORDER_ITEM_TABLE + " WHERE order_no = ?";
        String itemSql = """
                INSERT INTO %s (order_no, line_no, sku, name, category, price, qty)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.formatted(SchemaInitializer.ORDER_ITEM_TABLE);

        for (Order order : orders) {
            String orderNo = order.orderNo() == null ? null : order.orderNo().trim().toUpperCase(Locale.ROOT);
            jdbcTemplate.update(orderSql,
                    orderNo, order.customerName(), order.phone(), order.totalAmount(), order.status(),
                    order.payMethod(), order.invoiceType(), order.createdAt(), order.deliveredAt(),
                    order.trackingNo());
            jdbcTemplate.update(deleteItems, orderNo);
            List<OrderItem> items = order.items() == null ? List.of() : order.items();
            List<Object[]> rows = new ArrayList<>(items.size());
            for (int i = 0; i < items.size(); i++) {
                OrderItem item = items.get(i);
                rows.add(new Object[]{orderNo, i + 1, item.sku(), item.name(), item.category(),
                        item.price(), item.qty()});
            }
            if (!rows.isEmpty()) {
                jdbcTemplate.batchUpdate(itemSql, rows);
            }
        }
    }

    @Override
    public void saveShipments(List<Shipment> shipments) {
        if (shipments == null || shipments.isEmpty()) {
            return;
        }
        String shipmentSql = """
                INSERT INTO %s (tracking_no, company, status) VALUES (?, ?, ?)
                ON CONFLICT (tracking_no) DO UPDATE SET
                    company = EXCLUDED.company,
                    status = EXCLUDED.status
                """.formatted(SchemaInitializer.SHIPMENT_TABLE);
        String deleteEvents = "DELETE FROM " + SchemaInitializer.TRACKING_EVENT_TABLE + " WHERE tracking_no = ?";
        String eventSql = """
                INSERT INTO %s (tracking_no, seq, event_time, location, description) VALUES (?, ?, ?, ?, ?)
                """.formatted(SchemaInitializer.TRACKING_EVENT_TABLE);

        for (Shipment shipment : shipments) {
            jdbcTemplate.update(shipmentSql, shipment.trackingNo(), shipment.company(), shipment.status());
            jdbcTemplate.update(deleteEvents, shipment.trackingNo());
            List<TrackingEvent> events = shipment.events() == null ? List.of() : shipment.events();
            List<Object[]> rows = new ArrayList<>(events.size());
            for (int i = 0; i < events.size(); i++) {
                TrackingEvent event = events.get(i);
                rows.add(new Object[]{shipment.trackingNo(), i + 1, event.time(), event.location(),
                        event.description()});
            }
            if (!rows.isEmpty()) {
                jdbcTemplate.batchUpdate(eventSql, rows);
            }
        }
    }

    /** 组装订单与商品明细；orderNo 非空时只查该订单的明细。 */
    private List<Order> assemble(List<OrderRow> rows, String orderNo) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<String, List<OrderItem>> itemsByOrder = loadItems(orderNo, rows);
        List<Order> orders = new ArrayList<>(rows.size());
        for (OrderRow row : rows) {
            orders.add(row.toOrder(itemsByOrder.getOrDefault(row.orderNo(), List.of())));
        }
        return orders;
    }

    private Map<String, List<OrderItem>> loadItems(String orderNo, List<OrderRow> orders) {
        Map<String, List<OrderItem>> result = new LinkedHashMap<>();
        if (orderNo != null) {
            result.put(orderNo, new ArrayList<>(jdbcTemplate.query(
                    "SELECT " + ITEM_COLUMNS + " FROM " + SchemaInitializer.ORDER_ITEM_TABLE
                            + " WHERE order_no = ? ORDER BY line_no",
                    ITEM_ROW_MAPPER, orderNo)));
            return result;
        }
        if (orders.isEmpty()) {
            return result;
        }
        // 一次取回全部明细再按订单分组，避免按订单逐条查询
        jdbcTemplate.query("SELECT order_no, " + ITEM_COLUMNS + " FROM "
                        + SchemaInitializer.ORDER_ITEM_TABLE + " ORDER BY order_no, line_no",
                rs -> {
                    result.computeIfAbsent(rs.getString("order_no"), key -> new ArrayList<>())
                            .add(ITEM_ROW_MAPPER.mapRow(rs, 0));
                });
        return result;
    }

    private List<Shipment> findShipments(String where, Object... args) {
        List<ShipmentRow> rows = jdbcTemplate.query(
                "SELECT tracking_no, company, status FROM " + SchemaInitializer.SHIPMENT_TABLE + where,
                (rs, rowNum) -> new ShipmentRow(
                        rs.getString("tracking_no"), rs.getString("company"), rs.getString("status")),
                args);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<String, List<TrackingEvent>> events = new LinkedHashMap<>();
        jdbcTemplate.query("SELECT tracking_no, event_time, location, description FROM "
                        + SchemaInitializer.TRACKING_EVENT_TABLE
                        + (where.isBlank() ? "" : " WHERE tracking_no = ?") + " ORDER BY tracking_no, seq",
                rs -> {
                    events.computeIfAbsent(rs.getString("tracking_no"), key -> new ArrayList<>())
                            .add(new TrackingEvent(rs.getString("event_time"), rs.getString("location"),
                                    rs.getString("description")));
                },
                where.isBlank() ? new Object[]{} : args);
        List<Shipment> shipments = new ArrayList<>(rows.size());
        for (ShipmentRow row : rows) {
            shipments.add(new Shipment(row.trackingNo(), row.company(), row.status(),
                    events.getOrDefault(row.trackingNo(), List.of())));
        }
        return shipments;
    }

    private record OrderRow(String orderNo, String customerName, String phone, BigDecimal totalAmount,
                            String status, String payMethod, String invoiceType, String createdAt,
                            String deliveredAt, String trackingNo) {

        Order toOrder(List<OrderItem> items) {
            return new Order(orderNo, customerName, phone, items, totalAmount, status, payMethod,
                    invoiceType, createdAt, deliveredAt, trackingNo);
        }
    }

    private record ShipmentRow(String trackingNo, String company, String status) {
    }
}
