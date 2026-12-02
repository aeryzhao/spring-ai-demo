package org.aeryzhao.customerservice.service;

import org.aeryzhao.customerservice.model.Order;
import org.aeryzhao.customerservice.model.OrderItem;
import org.aeryzhao.customerservice.model.Shipment;
import org.aeryzhao.customerservice.model.TrackingEvent;
import org.aeryzhao.customerservice.support.InMemoryOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 订单查询逻辑：用内存仓储验证，不依赖数据库与本地数据文件。
 */
class OrderServiceTest {

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        InMemoryOrderRepository repository = new InMemoryOrderRepository()
                .add(new Order("JD202610120001", "张伟", "13800001111",
                        List.of(new OrderItem("100012043978", "Apple iPhone 17 128GB 黑色", "手机通讯",
                                new BigDecimal("5999.00"), 1)),
                        new BigDecimal("5999.00"), "已送达", "在线支付-微信", "电子普通发票",
                        "2026-10-12T10:21:00+08:00", "2026-10-23T15:40:00+08:00", "JDVA00012345678"))
                .add(new Order("JD202610090002", "张伟", "13800001111",
                        List.of(new OrderItem("100009876543", "米家空气净化器 5 Pro", "家用电器",
                                new BigDecimal("1299.00"), 1)),
                        new BigDecimal("1498.00"), "已送达", "在线支付-支付宝", "电子普通发票",
                        "2026-10-09T09:12:00+08:00", "2026-10-19T11:02:00+08:00", "JDVA00012340002"))
                .add(new Order("JD202610250005", "李娜", "13911112222",
                        List.of(new OrderItem("100007654321", "三体全集", "图书",
                                new BigDecimal("99.00"), 1)),
                        new BigDecimal("99.00"), "待发货", "在线支付-微信", "不开发票",
                        "2026-10-25T18:00:00+08:00", null, null))
                .addShipment(new Shipment("JDVA00012345678", "京东物流", "已签收",
                        List.of(new TrackingEvent("2026-10-23T15:40:00+08:00", "北京朝阳望京营业部",
                                "已签收，签收人：本人"))));
        orderService = new OrderService(repository);
    }

    @Test
    @DisplayName("全量订单可用于接口展示")
    void listsAllOrders() {
        assertThat(orderService.all()).hasSize(3);
    }

    @Test
    @DisplayName("按订单号查询，且大小写不敏感")
    void findsOrderByNo() {
        Optional<Order> order = orderService.find("jd202610120001");

        assertThat(order).isPresent();
        assertThat(order.get().customerName()).isEqualTo("张伟");
        assertThat(order.get().items()).hasSize(1);
    }

    @Test
    @DisplayName("按手机号后四位查询订单")
    void findsOrdersByPhone() {
        List<Order> orders = orderService.findByPhone("1111");

        assertThat(orders).isNotEmpty();
        assertThat(orders).allMatch(order -> order.phone().endsWith("1111"));
    }

    @Test
    @DisplayName("订单能关联到物流轨迹")
    void findsShipmentOfOrder() {
        Order order = orderService.find("JD202610120001").orElseThrow();

        Optional<Shipment> shipment = orderService.shipmentOf(order);

        assertThat(shipment).isPresent();
        assertThat(shipment.get().events()).isNotEmpty();
        assertThat(shipment.get().company()).isEqualTo("京东物流");
    }

    @Test
    @DisplayName("无运单的订单返回空物流")
    void returnsEmptyShipmentWhenAbsent() {
        Order order = orderService.find("JD202610250005").orElseThrow();

        assertThat(orderService.shipmentOf(order)).isEmpty();
        assertThat(orderService.shipmentOf(null)).isEmpty();
    }

    @Test
    @DisplayName("不存在的订单返回空")
    void returnsEmptyForUnknownOrder() {
        assertThat(orderService.find("JD-NOT-EXIST")).isEmpty();
        assertThat(orderService.find(null)).isEmpty();
    }
}
