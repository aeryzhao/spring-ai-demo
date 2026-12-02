package org.aeryzhao.customerservice.seed;

import org.aeryzhao.customerservice.config.CustomerServiceProperties;
import org.aeryzhao.customerservice.knowledge.KnowledgeStore;
import org.aeryzhao.customerservice.support.InMemoryDocumentRepository;
import org.aeryzhao.customerservice.support.InMemoryOrderRepository;
import org.aeryzhao.customerservice.support.InMemoryTicketRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 种子导入：数据库为空时从 data 目录导入，表里已有数据时不再覆盖。
 */
class LegacyFileSeederTest {

    private final ObjectMapper objectMapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    @DisplayName("空库时导入知识/订单/物流/工单")
    void importsEverythingWhenTablesEmpty(@TempDir Path dataDir) throws IOException {
        writeFixtures(dataDir);
        Counts counts = new Counts();

        LegacyFileSeeder seeder = newSeeder(dataDir, counts);
        seeder.run(null);

        assertThat(counts.documents.count()).isEqualTo(1);
        assertThat(counts.documents.loadAll().getFirst().title()).isEqualTo("我的商品是否可以退换货");
        assertThat(counts.orders.count()).isEqualTo(1);
        assertThat(counts.orders.findByOrderNo("jd202610120001")).isPresent();
        assertThat(counts.orders.findByOrderNo("JD202610120001").orElseThrow().items()).hasSize(1);
        assertThat(counts.orders.countShipments()).isEqualTo(1);
        assertThat(counts.orders.findShipment("JDVA00012345678").orElseThrow().events()).hasSize(2);
        assertThat(counts.tickets.count()).isEqualTo(1);
        assertThat(counts.tickets.findByTicketNo("TK202611250001")).isPresent();
    }

    @Test
    @DisplayName("表里已有数据时跳过导入，不覆盖线上数据")
    void skipsWhenAlreadySeeded(@TempDir Path dataDir) throws IOException {
        writeFixtures(dataDir);
        Counts counts = new Counts();
        LegacyFileSeeder seeder = newSeeder(dataDir, counts);

        seeder.run(null);
        seeder.run(null);

        assertThat(counts.documents.count()).isEqualTo(1);
        assertThat(counts.orders.count()).isEqualTo(1);
        assertThat(counts.tickets.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("没有种子文件时不报错")
    void toleratedMissingFiles(@TempDir Path dataDir) {
        Counts counts = new Counts();

        LegacyFileSeeder seeder = newSeeder(dataDir, counts);
        seeder.run(null);

        assertThat(counts.documents.count()).isZero();
        assertThat(counts.orders.count()).isZero();
        assertThat(counts.tickets.count()).isZero();
    }

    private LegacyFileSeeder newSeeder(Path dataDir, Counts counts) {
        CustomerServiceProperties properties = new CustomerServiceProperties(dataDir.toString(), 4, 600, 100, 20, null);
        return new LegacyFileSeeder(properties, new KnowledgeStore(properties),
                counts.documents, counts.orders, counts.tickets, objectMapper);
    }

    private void writeFixtures(Path dataDir) throws IOException {
        Path knowledgeDir = dataDir.resolve("knowledge");
        Files.createDirectories(knowledgeDir);
        Files.writeString(knowledgeDir.resolve("jd-tuihuanzhengce.md"), """
                ---
                id: jd-tuihuanzhengce
                title: "我的商品是否可以退换货"
                category: "售后服务"
                source: https://in.m.jd.com/help/app/tuihuanzhengce.html
                fetchedAt: 2026-10-25T13:10:00+08:00
                ---

                # 我的商品是否可以退换货

                自签收之日起 7 日内可以退货。
                """, StandardCharsets.UTF_8);

        Files.writeString(dataDir.resolve("orders.json"), """
                {
                  "orders": [
                    {
                      "orderNo": "JD202610120001",
                      "customerName": "张伟",
                      "phone": "13800001111",
                      "items": [
                        {"sku": "100012043978", "name": "Apple iPhone 17", "category": "手机通讯",
                         "price": 5999.0, "qty": 1}
                      ],
                      "totalAmount": 5999.0,
                      "status": "已送达",
                      "payMethod": "在线支付-微信",
                      "invoiceType": "电子普通发票",
                      "createdAt": "2026-10-12T10:21:00+08:00",
                      "deliveredAt": "2026-10-23T15:40:00+08:00",
                      "trackingNo": "JDVA00012345678"
                    }
                  ]
                }
                """, StandardCharsets.UTF_8);

        Files.writeString(dataDir.resolve("logistics.json"), """
                {
                  "shipments": [
                    {
                      "trackingNo": "JDVA00012345678",
                      "company": "京东物流",
                      "status": "已签收",
                      "events": [
                        {"time": "2026-10-22T20:10:00+08:00", "location": "北京亦庄分拣中心",
                         "description": "您的订单已出库"},
                        {"time": "2026-10-23T15:40:00+08:00", "location": "北京朝阳望京营业部",
                         "description": "已签收，签收人：本人"}
                      ]
                    }
                  ]
                }
                """, StandardCharsets.UTF_8);

        Files.writeString(dataDir.resolve("tickets.json"), """
                {
                  "tickets": [
                    {
                      "ticketNo": "TK202611250001",
                      "type": "转人工",
                      "orderNo": null,
                      "summary": "超出七天无理由期限，希望人工协商",
                      "phone": "13800001111",
                      "status": "已受理",
                      "createdAt": "2026-11-25T10:02:20.716691+08:00",
                      "sessionId": "f6d60e91",
                      "note": "由智能客服创建"
                    }
                  ]
                }
                """, StandardCharsets.UTF_8);
    }

    /** 一组内存仓储，便于断言导入结果。 */
    private static final class Counts {
        private final InMemoryDocumentRepository documents = new InMemoryDocumentRepository();
        private final InMemoryOrderRepository orders = new InMemoryOrderRepository();
        private final InMemoryTicketRepository tickets = new InMemoryTicketRepository();
    }
}
