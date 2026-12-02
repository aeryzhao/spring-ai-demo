package org.aeryzhao.customerservice.db;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 数据库表初始化。
 *
 * <p>知识文档、订单、物流、工单全部存 PostgreSQL，应用不再读写 data 下的业务文件。
 * DDL 全部是 {@code IF NOT EXISTS}，可重复执行；向量表由 PgVectorStore 自行初始化，
 * 索引指纹表由 {@code KnowledgeIndexService} 按需创建。</p>
 */
@Slf4j
@Component
public class SchemaInitializer {

    /** 表名集中在这里，仓储实现引用同一常量，避免拼写漂移。 */
    public static final String DOCUMENT_TABLE = "customer_service_document";
    public static final String ORDER_TABLE = "customer_service_order";
    public static final String ORDER_ITEM_TABLE = "customer_service_order_item";
    public static final String SHIPMENT_TABLE = "customer_service_shipment";
    public static final String TRACKING_EVENT_TABLE = "customer_service_tracking_event";
    public static final String TICKET_TABLE = "customer_service_ticket";

    private static final List<String> DDL = List.of(
            """
            CREATE TABLE IF NOT EXISTS %s (
                id           VARCHAR(128) PRIMARY KEY,
                title        TEXT NOT NULL,
                category     TEXT NOT NULL,
                source       TEXT,
                fetched_at   TEXT,
                content      TEXT NOT NULL,
                content_hash CHAR(64) NOT NULL,
                updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """.formatted(DOCUMENT_TABLE),
            """
            CREATE TABLE IF NOT EXISTS %s (
                order_no      VARCHAR(64) PRIMARY KEY,
                customer_name TEXT,
                phone         VARCHAR(32),
                total_amount  NUMERIC(12, 2),
                status        TEXT,
                pay_method    TEXT,
                invoice_type  TEXT,
                created_at    TEXT,
                delivered_at  TEXT,
                tracking_no   VARCHAR(64)
            )
            """.formatted(ORDER_TABLE),
            """
            CREATE TABLE IF NOT EXISTS %s (
                order_no VARCHAR(64) NOT NULL REFERENCES %s (order_no) ON DELETE CASCADE,
                line_no  INT NOT NULL,
                sku      VARCHAR(64),
                name     TEXT,
                category TEXT,
                price    NUMERIC(12, 2),
                qty      INT,
                PRIMARY KEY (order_no, line_no)
            )
            """.formatted(ORDER_ITEM_TABLE, ORDER_TABLE),
            """
            CREATE TABLE IF NOT EXISTS %s (
                tracking_no VARCHAR(64) PRIMARY KEY,
                company     TEXT,
                status      TEXT
            )
            """.formatted(SHIPMENT_TABLE),
            """
            CREATE TABLE IF NOT EXISTS %s (
                tracking_no VARCHAR(64) NOT NULL REFERENCES %s (tracking_no) ON DELETE CASCADE,
                seq         INT NOT NULL,
                event_time  TEXT,
                location    TEXT,
                description TEXT,
                PRIMARY KEY (tracking_no, seq)
            )
            """.formatted(TRACKING_EVENT_TABLE, SHIPMENT_TABLE),
            """
            CREATE TABLE IF NOT EXISTS %s (
                ticket_no  VARCHAR(64) PRIMARY KEY,
                type       TEXT,
                order_no   VARCHAR(64),
                summary    TEXT,
                phone      VARCHAR(32),
                status     TEXT,
                created_at TEXT,
                session_id VARCHAR(128),
                note       TEXT
            )
            """.formatted(TICKET_TABLE));

    private final JdbcTemplate jdbcTemplate;

    public SchemaInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void initialize() {
        for (String ddl : DDL) {
            jdbcTemplate.execute(ddl);
        }
        log.info("业务表已就绪：文档 / 订单 / 订单明细 / 运单 / 物流轨迹 / 工单");
    }
}
