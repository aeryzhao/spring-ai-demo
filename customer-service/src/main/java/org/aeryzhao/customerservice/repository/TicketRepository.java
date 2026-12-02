package org.aeryzhao.customerservice.repository;

import org.aeryzhao.customerservice.model.Ticket;

import java.util.List;
import java.util.Optional;

/**
 * 工单仓储：工单直接落库，不再写 data/tickets.json。
 */
public interface TicketRepository {

    void insert(Ticket ticket);

    Optional<Ticket> findByTicketNo(String ticketNo);

    /** 按会话过滤（sessionId 为空则返回全部），按创建时间倒序。 */
    List<Ticket> find(String sessionId);

    int count();

    /** 指定前缀下最大的工单号，没有则返回 null（用于生成当日序号）。 */
    String maxTicketNo(String prefix);
}
