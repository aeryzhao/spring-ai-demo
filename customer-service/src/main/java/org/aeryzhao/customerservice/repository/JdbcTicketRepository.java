package org.aeryzhao.customerservice.repository;

import org.aeryzhao.customerservice.db.SchemaInitializer;
import org.aeryzhao.customerservice.model.Ticket;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 工单的 PostgreSQL 实现。
 */
@Repository
public class JdbcTicketRepository implements TicketRepository {

    private static final String COLUMNS = "ticket_no, type, order_no, summary, phone, status, created_at, session_id, note";

    private static final RowMapper<Ticket> ROW_MAPPER = (rs, rowNum) -> new Ticket(
            rs.getString("ticket_no"),
            rs.getString("type"),
            rs.getString("order_no"),
            rs.getString("summary"),
            rs.getString("phone"),
            rs.getString("status"),
            rs.getString("created_at"),
            rs.getString("session_id"),
            rs.getString("note"));

    private final JdbcTemplate jdbcTemplate;

    public JdbcTicketRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void insert(Ticket ticket) {
        jdbcTemplate.update("""
                INSERT INTO %s (ticket_no, type, order_no, summary, phone, status, created_at, session_id, note)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.formatted(SchemaInitializer.TICKET_TABLE),
                ticket.ticketNo(), ticket.type(), ticket.orderNo(), ticket.summary(), ticket.phone(),
                ticket.status(), ticket.createdAt(), ticket.sessionId(), ticket.note());
    }

    @Override
    public Optional<Ticket> findByTicketNo(String ticketNo) {
        if (ticketNo == null || ticketNo.isBlank()) {
            return Optional.empty();
        }
        return jdbcTemplate.query("SELECT " + COLUMNS + " FROM " + SchemaInitializer.TICKET_TABLE
                        + " WHERE ticket_no = ?", ROW_MAPPER, ticketNo.trim())
                .stream().findFirst();
    }

    @Override
    public List<Ticket> find(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return jdbcTemplate.query("SELECT " + COLUMNS + " FROM " + SchemaInitializer.TICKET_TABLE
                    + " ORDER BY created_at DESC", ROW_MAPPER);
        }
        return jdbcTemplate.query("SELECT " + COLUMNS + " FROM " + SchemaInitializer.TICKET_TABLE
                + " WHERE session_id = ? ORDER BY created_at DESC", ROW_MAPPER, sessionId);
    }

    @Override
    public int count() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + SchemaInitializer.TICKET_TABLE, Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public String maxTicketNo(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return null;
        }
        return jdbcTemplate.query("SELECT MAX(ticket_no) FROM " + SchemaInitializer.TICKET_TABLE
                        + " WHERE ticket_no LIKE ?", (rs, rowNum) -> rs.getString(1), prefix + "%")
                .stream().filter(value -> value != null && !value.isBlank()).findFirst().orElse(null);
    }
}
