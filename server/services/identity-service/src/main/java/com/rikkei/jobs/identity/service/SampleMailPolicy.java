package com.rikkei.jobs.identity.service;

import com.rikkei.jobs.identity.config.AppProperties;
import java.util.Collection;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class SampleMailPolicy {
    public enum Decision { DEMO, NORMAL, BLOCK }

    private static final Pattern SINGLE_ADDRESS = Pattern.compile("[^\\s@,;<>:()]+@[^\\s@,;<>:()]+");
    private final JdbcTemplate jdbc;
    private final AppProperties props;
    private final boolean enabled;

    public SampleMailPolicy(JdbcTemplate jdbc, AppProperties props, @Value("${sample.data.enabled:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.props = props;
        this.enabled = enabled;
    }

    public Decision decide(boolean sampleOrigin, Collection<String> recipients) {
        if (!enabled) return Decision.NORMAL;
        if (recipients == null || recipients.isEmpty()) return Decision.BLOCK;
        String dataset = null;
        boolean ordinary = false;
        try {
            for (String recipient : recipients) {
                if (recipient == null || !SINGLE_ADDRESS.matcher(recipient).matches()) return Decision.BLOCK;
                String email = recipient.toLowerCase(Locale.ROOT);
                // HR creation flushes the new account before sending. The company may
                // already be registered even when this new HR account is not.
                var owner = jdbc.queryForObject("""
                        SELECT e.dataset, MAX(CASE WHEN e.kind <> 'company' THEN 1 ELSE 0 END)
                          FROM public.users u
                          LEFT JOIN sample_data.identity_delivery e ON
                            (e.kind <> 'company' AND e.real_id = CAST(u.id AS text))
                            OR (e.kind = 'company' AND e.real_id = CAST(u.company_id AS text))
                         WHERE u.email = ?
                        GROUP BY e.dataset
                        """, (rs, row) -> new Owner(rs.getString(1), rs.getInt(2) == 1), email);
                if (owner == null) return Decision.BLOCK;
                if (owner.dataset() == null) {
                    if (email.endsWith("@sample.rikkeijobs.test")) return Decision.BLOCK;
                    ordinary = true;
                } else {
                    if (!owner.registered() || !email.endsWith("@sample.rikkeijobs.test")
                            || dataset != null && !dataset.equals(owner.dataset())) return Decision.BLOCK;
                    dataset = owner.dataset();
                }
            }
        } catch (DataAccessException unavailable) {
            return Decision.BLOCK;
        }
        if (ordinary) return sampleOrigin || dataset != null ? Decision.BLOCK : Decision.NORMAL;
        var mail = props.getMail();
        return "mailhog".equals(mail.getDemoHost()) && mail.getDemoPort() == 1025 ? Decision.DEMO : Decision.BLOCK;
    }

    private record Owner(String dataset, boolean registered) {}
}
