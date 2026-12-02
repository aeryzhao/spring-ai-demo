package org.aeryzhao.customerservice.service;

import lombok.extern.slf4j.Slf4j;
import org.aeryzhao.customerservice.model.Ticket;
import org.aeryzhao.customerservice.repository.TicketRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * 客服工单：模型通过工具调用创建售后申请 / 转人工工单，工单直接写入 PostgreSQL。
 *
 * <p>工单号形如 {@code TK202612020001}：日期 + 当日序号，序号由库内已有工单号推导，
 * 并发下靠主键冲突重试保证不重复。</p>
 */
@Slf4j
@Service
public class TicketService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final int MAX_ATTEMPTS = 20;

    private final TicketRepository ticketRepository;

    public TicketService(TicketRepository ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    public Ticket create(String type, String orderNo, String summary, String phone, String sessionId, String note) {
        String now = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        String prefix = "TK" + LocalDate.now().format(DATE);

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Ticket ticket = new Ticket(
                    prefix + String.format("%04d", nextSequence(prefix)),
                    type == null ? "转人工" : type,
                    orderNo,
                    summary,
                    phone,
                    "已受理",
                    now,
                    sessionId,
                    note);
            try {
                ticketRepository.insert(ticket);
                log.info("创建工单 {} type={} order={}", ticket.ticketNo(), type, orderNo);
                return ticket;
            } catch (DuplicateKeyException e) {
                log.warn("工单号 {} 已被占用，重试第 {} 次", ticket.ticketNo(), attempt + 1);
            }
        }
        throw new IllegalStateException("工单号生成失败：连续 " + MAX_ATTEMPTS + " 次冲突");
    }

    public Optional<Ticket> find(String ticketNo) {
        return ticketNo == null ? Optional.empty()
                : ticketRepository.findByTicketNo(ticketNo.trim().toUpperCase());
    }

    public List<Ticket> list(String sessionId) {
        return ticketRepository.find(sessionId);
    }

    private int nextSequence(String prefix) {
        String max = ticketRepository.maxTicketNo(prefix);
        if (max == null || max.length() <= prefix.length()) {
            return 1;
        }
        try {
            return Integer.parseInt(max.substring(prefix.length())) + 1;
        } catch (NumberFormatException e) {
            log.warn("工单号格式异常，从头开始计数：{}", max);
            return 1;
        }
    }
}
