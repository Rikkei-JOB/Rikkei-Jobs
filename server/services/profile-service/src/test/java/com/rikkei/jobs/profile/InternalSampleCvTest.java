package com.rikkei.jobs.profile;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.rikkei.jobs.profile.controller.InternalSampleCvController;
import com.rikkei.jobs.profile.service.CvPdfRenderer;
import com.rikkei.jobs.profile.service.CvService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class InternalSampleCvTest {
    private final UUID owner = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final String key = UUID.randomUUID().toString();
    private final CvService service = mock(CvService.class);
    private final CvPdfRenderer renderer = mock(CvPdfRenderer.class);
    private final JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:h2:mem:" + owner + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1"));

    private InternalSampleCvController controller(boolean enabled, String secret) {
        return new InternalSampleCvController(service, renderer, jdbc, enabled, secret);
    }

    @Test
    void disabledOrInvalidSecretNeverReachesStorage() {
        assertEquals(404, controller(false, key).pdf(owner, id, key).getStatusCode().value());
        assertEquals(401, controller(true, key).pdf(owner, id, null).getStatusCode().value());
        assertEquals(401, controller(true, key).pdf(owner, id, "wrong").getStatusCode().value());
        assertEquals(401, controller(true, "").pdf(owner, id, "").getStatusCode().value());
        verifyNoInteractions(service, renderer);
    }

    @Test
    void requiresRegisteredPairAndActualOwner() {
        jdbc.execute("CREATE SCHEMA sample_data");
        jdbc.execute("CREATE TABLE sample_data.profile_delivery(owner_id text, cv_id text)");
        jdbc.execute("CREATE SCHEMA profile");
        jdbc.execute("CREATE TABLE profile.cvs(id uuid, user_id uuid)");
        var controller = controller(true, key);
        jdbc.update("INSERT INTO profile.cvs VALUES (?,?)", id, owner);
        assertEquals(404, controller.pdf(owner, id, key).getStatusCode().value());
        jdbc.update("INSERT INTO sample_data.profile_delivery VALUES (?,?)", owner.toString(), id.toString());
        assertEquals(404, controller.pdf(UUID.randomUUID(), id, key).getStatusCode().value());
        assertEquals(404, controller.pdf(owner, UUID.randomUUID(), key).getStatusCode().value());
        jdbc.update("UPDATE profile.cvs SET user_id=?", UUID.randomUUID());
        assertEquals(404, controller.pdf(owner, id, key).getStatusCode().value());
        verifyNoInteractions(service, renderer);
        jdbc.update("UPDATE profile.cvs SET user_id=?", owner);
        var rendered = mock(CvService.Rendered.class);
        when(service.render(owner, id)).thenReturn(rendered);
        when(renderer.render(rendered)).thenReturn(new byte[] {1, 2});
        var response = controller.pdf(owner, id, key);
        assertArrayEquals(new byte[] {1, 2}, response.getBody());
        assertEquals("no-store", response.getHeaders().getCacheControl());
    }
}
