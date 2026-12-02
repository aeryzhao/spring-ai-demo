package org.aeryzhao.customerservice.repository;

import org.aeryzhao.customerservice.model.Order;
import org.aeryzhao.customerservice.model.Shipment;

import java.util.List;
import java.util.Optional;

/**
 * 订单与物流仓储。运行期只查数据库，不再读 data/orders.json、data/logistics.json。
 */
public interface OrderRepository {

    List<Order> findAll();

    Optional<Order> findByOrderNo(String orderNo);

    /** 按手机号后几位模糊匹配。 */
    List<Order> findByPhoneSuffix(String suffix);

    int count();

    Optional<Shipment> findShipment(String trackingNo);

    int countShipments();

    /** 覆盖写入订单及其明细（同订单号先删明细再写）。 */
    void saveAll(List<Order> orders);

    /** 覆盖写入运单及其轨迹。 */
    void saveShipments(List<Shipment> shipments);
}
