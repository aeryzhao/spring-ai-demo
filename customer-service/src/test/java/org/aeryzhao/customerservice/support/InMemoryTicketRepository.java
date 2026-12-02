package org.aeryzhao.customerservice.support;

import org.aeryzhao.customerservice.model.Ticket;
import org.aeryzhao.customerservice.repository.TicketRepository;
import org.springframework.dao.DuplicateKeyException;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 测试用的内存工单仓储：主键冲突时抛 {@link DuplicateKeyException}，与数据库行为一致。
 */
public class InMemoryTicketRepository implements TicketRepository {

    private final Map<String, Ticket> tickets = new LinkedHashMap<>();

    @Override
    public void insert(Ticket ticket) {
        if (tickets.containsKey(ticket.ticketNo())) {
            throw new DuplicateKeyException("工单号已存在：" + ticket.ticketNo());
        }
        tickets.put(ticket.ticketNo(), ticket);
    }

    @Override
    public Optional<Ticket> findByTicketNo(String ticketNo) {
        return ticketNo == null ? Optional.empty() : Optional.ofNullable(tickets.get(ticketNo.trim()));
    }

    @Override
    public List<Ticket> find(String sessionId) {
        return tickets.values().stream()
                .filter(ticket -> sessionId == null || sessionId.isBlank() || sessionId.equals(ticket.sessionId()))
                .sorted(Comparator.comparing(Ticket::createdAt).reversed())
                .toList();
    }

    @Override
    public int count() {
        return tickets.size();
    }

    @Override
    public String maxTicketNo(String prefix) {
        return tickets.keySet().stream()
                .filter(no -> no.startsWith(prefix))
                .max(String::compareTo)
                .orElse(null);
    }
}
