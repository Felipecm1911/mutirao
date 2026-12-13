package br.com.mutirao.notifications;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import br.com.mutirao.shared.Clock;

/** Todo dia às 8h: avisa os responsáveis das tarefas abertas que vencem amanhã. Rodar de novo não duplica. */
@Component
class DueSoonJob {

    private final JdbcTemplate jdbc;
    private final Notifier notifier;
    private final Clock clock;

    DueSoonJob(JdbcTemplate jdbc, Notifier notifier, Clock clock) {
        this.jdbc = jdbc;
        this.notifier = notifier;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 8 * * *", zone = "${app.zone}")
    @Transactional
    public void daily() {
        run(clock.today());
    }

    int run(LocalDate today) {
        LocalDate tomorrow = today.plusDays(1);
        int[] sent = { 0 };
        jdbc.query("""
                select t.id, t.project_id, p.key || '-' || t.number, t.title, a.user_id
                from task t join project p on p.id = t.project_id join task_assignee a on a.task_id = t.id
                where t.due_date = ? and t.completed_at is null and p.archived_at is null
                """, rs -> {
            UUID task = rs.getObject(1, UUID.class);
            UUID user = rs.getObject(5, UUID.class);
            notifier.notifyOnce(user, Notifier.Type.DUE_SOON, rs.getObject(2, UUID.class), task,
                    rs.getString(3) + " vence amanhã: " + rs.getString(4), "due:" + task + ":" + tomorrow + ":" + user);
            sent[0]++;
        }, tomorrow);
        return sent[0];
    }
}
