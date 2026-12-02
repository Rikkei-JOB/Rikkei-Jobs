package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.util.GapCalculator;
import com.rikkei.jobs.learning.util.GapItem;
import com.rikkei.jobs.learning.util.GapOutcome;
import com.rikkei.jobs.learning.util.GapPriority;
import com.rikkei.jobs.learning.util.GapRequirement;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GapCalculatorTest {

    private final Map<String, UUID> ids = new HashMap<>();

    private UUID id(String code) {
        return ids.computeIfAbsent(code, c -> UUID.randomUUID());
    }

    private GapRequirement req(String code, boolean mandatory, int required) {
        return new GapRequirement(id(code), code, mandatory, required);
    }

    private Map<UUID, BigDecimal> scores(Object... pairs) {
        Map<UUID, BigDecimal> m = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(id((String) pairs[i]), new BigDecimal((String) pairs[i + 1]));
        }
        return m;
    }

    private List<GapRequirement> javaBackend() {
        return List.of(req("JAVA", true, 70), req("OOP", true, 60), req("SQL", true, 60),
                req("SPRING_BOOT", true, 60), req("REST_API", true, 60), req("GIT", true, 50),
                req("TESTING", false, 50), req("DOCKER", false, 40));
    }

    private List<GapRequirement> jd7() {
        return List.of(req("JAVA", true, 60), req("SQL", true, 60), req("GIT", true, 60));
    }

    private void assertItem(GapItem item, String code, String gap, GapPriority priority) {
        assertThat(item.code()).isEqualTo(code);
        assertThat(item.gap()).isEqualByComparingTo(gap);
        assertThat(item.priority()).isEqualTo(priority);
    }

    @Test
    void example1C1JavaBackend() {
        GapOutcome out = GapCalculator.calculate(javaBackend(), scores(
                "JAVA", "82.058824", "SPRING_BOOT", "80.454545", "SQL", "81.153846", "GIT", "90"));

        assertThat(out.readiness()).isEqualTo(50);
        assertThat(out.items()).hasSize(8);
        List<GapItem> m = out.missing();
        assertThat(m).hasSize(4);
        assertItem(m.get(0), "OOP", "60.00", GapPriority.HIGH);
        assertItem(m.get(1), "REST_API", "60.00", GapPriority.HIGH);
        assertItem(m.get(2), "TESTING", "50.00", GapPriority.MEDIUM);
        assertItem(m.get(3), "DOCKER", "40.00", GapPriority.MEDIUM);
        assertThat(out.items().stream().filter(GapItem::achieved).toList()).hasSize(4)
                .allSatisfy(i -> assertThat(i.gap()).isEqualByComparingTo("0.00"));
    }

    @Test
    void example2C3JavaBackend() {
        GapOutcome out = GapCalculator.calculate(javaBackend(),
                scores("JAVA", "49.117647", "SQL", "58.846154"));

        assertThat(out.readiness()).isEqualTo(0);
        List<GapItem> m = out.missing();
        assertThat(m).hasSize(8);
        assertItem(m.get(0), "OOP", "60.00", GapPriority.HIGH);
        assertItem(m.get(1), "REST_API", "60.00", GapPriority.HIGH);
        assertItem(m.get(2), "SPRING_BOOT", "60.00", GapPriority.HIGH);
        assertItem(m.get(3), "GIT", "50.00", GapPriority.HIGH);
        assertItem(m.get(4), "TESTING", "50.00", GapPriority.MEDIUM);
        assertItem(m.get(5), "DOCKER", "40.00", GapPriority.MEDIUM);
        assertItem(m.get(6), "JAVA", "20.88", GapPriority.HIGH);
        assertItem(m.get(7), "SQL", "1.15", GapPriority.LOW);
        assertThat(m.get(6).current()).isEqualByComparingTo("49.12");
        assertThat(m.get(7).current()).isEqualByComparingTo("58.85");
    }

    @Test
    void example3C3Jd7() {
        GapOutcome out = GapCalculator.calculate(jd7(),
                scores("JAVA", "49.117647", "SQL", "58.846154"));

        assertThat(out.readiness()).isEqualTo(0);
        List<GapItem> m = out.missing();
        assertThat(m).hasSize(3);
        assertItem(m.get(0), "GIT", "60.00", GapPriority.HIGH);
        assertItem(m.get(1), "JAVA", "10.88", GapPriority.MEDIUM);
        assertItem(m.get(2), "SQL", "1.15", GapPriority.LOW);
    }

    @Test
    void example4C2Jd7() {
        GapOutcome out = GapCalculator.calculate(jd7(),
                scores("JAVA", "65", "SQL", "65", "GIT", "80"));

        assertThat(out.readiness()).isEqualTo(100);
        assertThat(out.missing()).isEmpty();
        assertThat(out.items()).hasSize(3)
                .allSatisfy(i -> assertThat(i.gap()).isEqualByComparingTo("0.00"));
    }

    @ParameterizedTest
    @CsvSource({
            "true, 100, 80.00, 20.00, MEDIUM",
            "true, 100, 79.99, 20.01, HIGH",
            "true, 100, 90.00, 10.00, LOW",
            "true, 100, 89.99, 10.01, MEDIUM",
            "false, 60, 0, 60.00, MEDIUM",
            "false, 10, 0, 10.00, LOW"
    })
    void priorityBoundaries(boolean mandatory, int required, String current, String gap,
                            GapPriority priority) {
        GapOutcome out = GapCalculator.calculate(List.of(req("X", mandatory, required)),
                scores("X", current));

        GapItem item = out.items().get(0);
        assertThat(item.gap()).isEqualByComparingTo(gap);
        assertThat(item.priority()).isEqualTo(priority);
    }

    @Test
    void currentAboveRequiredHasZeroGap() {
        GapItem item = GapCalculator.calculate(List.of(req("X", true, 70)),
                scores("X", "82.058824")).items().get(0);

        assertThat(item.current()).isEqualByComparingTo("82.06");
        assertThat(item.gap()).isEqualByComparingTo("0.00");
        assertThat(item.achieved()).isTrue();
    }

    @Test
    void scoreIsRoundedBeforeComparing() {
        GapItem met = GapCalculator.calculate(List.of(req("X", true, 70)),
                scores("X", "69.995")).items().get(0);
        assertThat(met.current()).isEqualByComparingTo("70.00");
        assertThat(met.achieved()).isTrue();

        GapItem notMet = GapCalculator.calculate(List.of(req("X", true, 70)),
                scores("X", "69.994")).items().get(0);
        assertThat(notMet.current()).isEqualByComparingTo("69.99");
        assertThat(notMet.gap()).isEqualByComparingTo("0.01");
        assertThat(notMet.priority()).isEqualTo(GapPriority.LOW);
        assertThat(notMet.achieved()).isFalse();
    }

    @Test
    void missingScoreCountsAsZero() {
        GapItem item = GapCalculator.calculate(List.of(req("X", false, 45)), Map.of())
                .items().get(0);

        assertThat(item.current()).isEqualByComparingTo("0.00");
        assertThat(item.gap()).isEqualByComparingTo("45.00");
    }

    @ParameterizedTest
    @CsvSource({"3, 8, 38", "1, 3, 33", "2, 3, 67", "5, 8, 63"})
    void readinessRoundsHalfUp(int achieved, int total, int expected) {
        List<GapRequirement> reqs = new ArrayList<>();
        Map<UUID, BigDecimal> sc = new HashMap<>();
        IntStream.range(0, total).forEach(i -> {
            GapRequirement r = req("S" + i, true, 50);
            reqs.add(r);
            if (i < achieved) {
                sc.put(r.skillId(), new BigDecimal("50"));
            }
        });

        assertThat(GapCalculator.calculate(reqs, sc).readiness()).isEqualTo(expected);
    }

    @Test
    void emptyRequirementsGiveZeroReadinessAndNoItems() {
        GapOutcome out = GapCalculator.calculate(List.of(), Map.of());

        assertThat(out.readiness()).isZero();
        assertThat(out.items()).isEmpty();
        assertThat(out.missing()).isEmpty();
    }

    @Test
    void tiesBrokenByMandatoryThenCode() {
        GapOutcome out = GapCalculator.calculate(List.of(
                req("B_SKILL", false, 60), req("Z_SKILL", true, 60), req("A_SKILL", true, 60)),
                Map.of());

        assertThat(out.items()).extracting(GapItem::code)
                .containsExactly("A_SKILL", "Z_SKILL", "B_SKILL");
    }

    @Test
    void doesNotMutateInputs() {
        List<GapRequirement> reqs = List.copyOf(List.of(
                req("B", false, 60), req("A", true, 70), req("C", true, 10)));
        Map<UUID, BigDecimal> sc = Map.copyOf(scores("A", "10.123", "C", "99"));

        GapCalculator.calculate(reqs, sc);

        assertThat(reqs).extracting(GapRequirement::code).containsExactly("B", "A", "C");
        assertThat(sc).hasSize(2);
        assertThat(sc.get(id("A"))).isEqualTo(new BigDecimal("10.123"));
    }
}
