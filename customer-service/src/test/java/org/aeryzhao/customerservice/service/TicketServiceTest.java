package org.aeryzhao.customerservice.service;

import org.aeryzhao.customerservice.model.Ticket;
import org.aeryzhao.customerservice.support.InMemoryTicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工单号生成与查询：工单号由库内已有数据推导，冲突时重试。
 */
class TicketServiceTest {

    private static final String TODAY_PREFIX = "TK" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));

    private InMemoryTicketRepository repository;
    private TicketService ticketService;

    @BeforeEach
    void setUp() {
        repository = new InMemoryTicketRepository();
        ticketService = new TicketService(repository);
    }

    @Test
    @DisplayName("同日工单号从 0001 开始递增")
    void generatesSequentialTicketNo() {
        Ticket first = ticketService.create("转人工", null, "第一次", "13800001111", "s-1", "备注");
        Ticket second = ticketService.create("转人工", null, "第二次", "13800001111", "s-1", "备注");

        assertThat(first.ticketNo()).isEqualTo(TODAY_PREFIX + "0001");
        assertThat(second.ticketNo()).isEqualTo(TODAY_PREFIX + "0002");
        assertThat(first.status()).isEqualTo("已受理");
        assertThat(repository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("类型为空时按转人工处理")
    void defaultsTypeToHuman() {
        Ticket ticket = ticketService.create(null, null, "诉求", "", "s-2", "备注");

        assertThat(ticket.type()).isEqualTo("转人工");
    }

    @Test
    @DisplayName("工单号冲突时自动重试并取下一个序号")
    void retriesOnDuplicateTicketNo() {
        // 模拟并发：先有 0001，但第一次取序号时看到的是过期数据（返回 null）
        repository.insert(new Ticket(TODAY_PREFIX + "0001", "转人工", null, "已存在", "", "已受理",
                "2026-12-02T09:00:00+08:00", "s-3", null));
        InMemoryTicketRepository staleOnce = new InMemoryTicketRepository() {
            private boolean firstCall = true;

            @Override
            public String maxTicketNo(String prefix) {
                if (firstCall) {
                    firstCall = false;
                    return null;
                }
                return super.maxTicketNo(prefix);
            }
        };
        staleOnce.insert(new Ticket(TODAY_PREFIX + "0001", "转人工", null, "已存在", "", "已受理",
                "2026-12-02T09:00:00+08:00", "s-3", null));
        TicketService service = new TicketService(staleOnce);

        Ticket created = service.create("转人工", null, "并发创建", "", "s-3", "备注");

        assertThat(created.ticketNo()).isEqualTo(TODAY_PREFIX + "0002");
        assertThat(staleOnce.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("按工单号查询，大小写不敏感")
    void findsTicketByNo() {
        Ticket created = ticketService.create("退款退货", "JD202610120001", "屏幕坏点", "13800001111",
                "s-4", "备注");

        assertThat(ticketService.find(created.ticketNo().toLowerCase())).isPresent();
        assertThat(ticketService.find("TK-NOT-EXIST")).isEmpty();
        assertThat(ticketService.find(null)).isEmpty();
    }

    @Test
    @DisplayName("按会话过滤工单列表")
    void listsTicketsBySession() {
        ticketService.create("转人工", null, "A", "", "session-a", null);
        ticketService.create("转人工", null, "B", "", "session-b", null);

        List<Ticket> filtered = ticketService.list("session-a");

        assertThat(filtered).hasSize(1);
        assertThat(filtered.getFirst().summary()).isEqualTo("A");
        assertThat(ticketService.list(null)).hasSize(2);
    }
}
