package org.aeryzhao.customerservice.service;

import lombok.extern.slf4j.Slf4j;
import org.aeryzhao.customerservice.model.Order;
import org.aeryzhao.customerservice.model.Shipment;
import org.aeryzhao.customerservice.repository.OrderRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * 订单与物流查询（数据存 PostgreSQL，由 {@link OrderRepository} 提供）。
 *
 * <p>真实项目里把仓储实现换成订单中心 / 物流网关的调用即可，工具层与提示词无需改动。</p>
 */
@Slf4j
@Service
public class OrderService {

    private final OrderRepository orderRepository;

    public OrderService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public Optional<Order> find(String orderNo) {
        return orderRepository.findByOrderNo(orderNo);
    }

    /** 按手机号查询：取后四位做模糊匹配，兼容用户只记得尾号的情况。 */
    public List<Order> findByPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return List.of();
        }
        String trimmed = phone.trim();
        String suffix = trimmed.length() >= 4 ? trimmed.substring(trimmed.length() - 4) : trimmed;
        return orderRepository.findByPhoneSuffix(suffix);
    }

    public List<Order> all() {
        return orderRepository.findAll();
    }

    public Optional<Shipment> findShipment(String trackingNo) {
        return orderRepository.findShipment(trackingNo);
    }

    public Optional<Shipment> shipmentOf(Order order) {
        return order == null ? Optional.empty() : findShipment(order.trackingNo());
    }
}
