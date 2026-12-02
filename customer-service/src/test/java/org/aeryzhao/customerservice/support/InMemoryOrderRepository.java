package org.aeryzhao.customerservice.support;

import org.aeryzhao.customerservice.model.Order;
import org.aeryzhao.customerservice.repository.OrderRepository;
import org.aeryzhao.customerservice.model.Shipment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 测试用的内存订单仓储：避免单元测试依赖 PostgreSQL。
 */
public class InMemoryOrderRepository implements OrderRepository {

    private final Map<String, Order> orders = new LinkedHashMap<>();
    private final Map<String, Shipment> shipments = new LinkedHashMap<>();

    public InMemoryOrderRepository add(Order order) {
        orders.put(order.orderNo().toUpperCase(Locale.ROOT), order);
        return this;
    }

    public InMemoryOrderRepository addShipment(Shipment shipment) {
        shipments.put(shipment.trackingNo(), shipment);
        return this;
    }

    @Override
    public List<Order> findAll() {
        return List.copyOf(orders.values());
    }

    @Override
    public Optional<Order> findByOrderNo(String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(orders.get(orderNo.trim().toUpperCase(Locale.ROOT)));
    }

    @Override
    public List<Order> findByPhoneSuffix(String suffix) {
        if (suffix == null || suffix.isBlank()) {
            return List.of();
        }
        List<Order> matched = new ArrayList<>();
        for (Order order : orders.values()) {
            if (order.phone() != null && order.phone().endsWith(suffix.trim())) {
                matched.add(order);
            }
        }
        return matched;
    }

    @Override
    public int count() {
        return orders.size();
    }

    @Override
    public Optional<Shipment> findShipment(String trackingNo) {
        return trackingNo == null ? Optional.empty() : Optional.ofNullable(shipments.get(trackingNo.trim()));
    }

    @Override
    public int countShipments() {
        return shipments.size();
    }

    @Override
    public void saveAll(List<Order> items) {
        items.forEach(this::add);
    }

    @Override
    public void saveShipments(List<Shipment> items) {
        items.forEach(this::addShipment);
    }
}
