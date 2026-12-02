package org.aeryzhao.customerservice.seed;

import lombok.extern.slf4j.Slf4j;
import org.aeryzhao.customerservice.config.CustomerServiceProperties;
import org.aeryzhao.customerservice.knowledge.KnowledgeDocument;
import org.aeryzhao.customerservice.knowledge.KnowledgeStore;
import org.aeryzhao.customerservice.model.Order;
import org.aeryzhao.customerservice.model.Shipment;
import org.aeryzhao.customerservice.model.Ticket;
import org.aeryzhao.customerservice.repository.DocumentRepository;
import org.aeryzhao.customerservice.repository.OrderRepository;
import org.aeryzhao.customerservice.repository.TicketRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 一次性种子导入：数据库为空时，把 data 目录下的历史文件导入 PostgreSQL。
 *
 * <p>运行期只有这一处会读本地文件，且仅当对应表为空时才触发；导入完成后数据库就是唯一数据源，
 * data 目录可以直接删除。表里已有数据时完全跳过，不会覆盖线上数据。</p>
 */
@Slf4j
@Component
public class LegacyFileSeeder implements ApplicationRunner {

    private final CustomerServiceProperties properties;
    private final KnowledgeStore knowledgeStore;
    private final DocumentRepository documentRepository;
    private final OrderRepository orderRepository;
    private final TicketRepository ticketRepository;
    private final ObjectMapper objectMapper;

    public LegacyFileSeeder(CustomerServiceProperties properties,
                            KnowledgeStore knowledgeStore,
                            DocumentRepository documentRepository,
                            OrderRepository orderRepository,
                            TicketRepository ticketRepository,
                            ObjectMapper objectMapper) {
        this.properties = properties;
        this.knowledgeStore = knowledgeStore;
        this.documentRepository = documentRepository;
        this.orderRepository = orderRepository;
        this.ticketRepository = ticketRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        int documents = seedDocuments();
        int[] orders = seedOrders();
        int tickets = seedTickets();
        if (documents + orders[0] + orders[1] + tickets > 0) {
            log.info("已从本地种子文件导入：知识 {} 篇、订单 {} 个、运单 {} 条、工单 {} 张；"
                            + "数据库现在是唯一数据源，确认无误后可删除 data 目录",
                    documents, orders[0], orders[1], tickets);
        }
    }

    /** 知识文档：data/knowledge/*.md → customer_service_document。 */
    int seedDocuments() {
        if (documentRepository.count() > 0) {
            return 0;
        }
        Path knowledgeDir = properties.knowledgePath();
        if (!Files.isDirectory(knowledgeDir)) {
            return 0;
        }
        List<KnowledgeDocument> documents = knowledgeStore.loadAll();
        if (documents.isEmpty()) {
            return 0;
        }
        documentRepository.upsert(documents);
        log.info("导入知识文档 {} 篇", documents.size());
        return documents.size();
    }

    /** 订单与物流：data/orders.json、data/logistics.json → 订单/明细/运单/轨迹表。 */
    int[] seedOrders() {
        if (orderRepository.count() > 0) {
            return new int[]{0, 0};
        }
        int orderCount = 0;
        int shipmentCount = 0;
        Path ordersFile = properties.dataPath().resolve("orders.json");
        Path logisticsFile = properties.dataPath().resolve("logistics.json");
        try {
            if (Files.exists(ordersFile)) {
                OrdersFile file = objectMapper.readValue(ordersFile.toFile(), OrdersFile.class);
                if (!file.orders().isEmpty()) {
                    orderRepository.saveAll(file.orders());
                    orderCount = file.orders().size();
                }
            }
            if (Files.exists(logisticsFile)) {
                ShipmentsFile file = objectMapper.readValue(logisticsFile.toFile(), ShipmentsFile.class);
                if (!file.shipments().isEmpty()) {
                    orderRepository.saveShipments(file.shipments());
                    shipmentCount = file.shipments().size();
                }
            }
        } catch (JacksonException e) {
            log.warn("导入订单/物流种子数据失败：{}", e.getMessage());
        }
        if (orderCount > 0 || shipmentCount > 0) {
            log.info("导入订单 {} 个、运单 {} 条", orderCount, shipmentCount);
        }
        return new int[]{orderCount, shipmentCount};
    }

    /** 工单：data/tickets.json → customer_service_ticket（保留原工单号）。 */
    int seedTickets() {
        if (ticketRepository.count() > 0) {
            return 0;
        }
        Path file = properties.dataPath().resolve("tickets.json");
        if (!Files.exists(file)) {
            return 0;
        }
        try {
            TicketsFile wrapper = objectMapper.readValue(file.toFile(), TicketsFile.class);
            for (Ticket ticket : wrapper.tickets()) {
                ticketRepository.insert(ticket);
            }
            if (!wrapper.tickets().isEmpty()) {
                log.info("导入工单 {} 张", wrapper.tickets().size());
            }
            return wrapper.tickets().size();
        } catch (JacksonException e) {
            log.warn("导入工单种子数据失败：{}", e.getMessage());
            return 0;
        }
    }

    private record OrdersFile(List<Order> orders) {
        private OrdersFile {
            orders = orders == null ? List.of() : orders;
        }
    }

    private record ShipmentsFile(List<Shipment> shipments) {
        private ShipmentsFile {
            shipments = shipments == null ? List.of() : shipments;
        }
    }

    private record TicketsFile(List<Ticket> tickets) {
        private TicketsFile {
            tickets = tickets == null ? List.of() : tickets;
        }
    }
}
