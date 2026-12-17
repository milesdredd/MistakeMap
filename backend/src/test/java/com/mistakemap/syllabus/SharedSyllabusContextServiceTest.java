package com.mistakemap.syllabus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mistakemap.geniffy.GeniffyClient;
import com.mistakemap.geniffy.GeniffyDtos;
import com.mistakemap.geniffy.GeniffyException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SharedSyllabusContextServiceTest {

    private static final SharedSyllabusObjective GEOMETRY_OBJECTIVE =
            new SharedSyllabusObjective(
                    "jee_advanced.geometry.triangles",
                    "JEE_ADVANCED",
                    "Geometry",
                    "Triangles",
                    Set.of("geometry.angle_sum_error")
            );

    private GeniffyClient client;
    private SharedSyllabusObjectiveCatalog catalog;
    private SharedSyllabusContextService service;

    @BeforeEach
    void setUp() {
        client = mock(GeniffyClient.class);
        catalog = mock(SharedSyllabusObjectiveCatalog.class);
        service = new SharedSyllabusContextService(
                client,
                new SharedSyllabusSpaceResolver(),
                catalog
        );
        when(catalog.loadObjectives()).thenReturn(List.of(GEOMETRY_OBJECTIVE));
    }

    @Test
    void recallsSharedSpaceWithFixedPublicRequestAndMatchesLocalObjective() {
        when(client.briefing(
                eq(SharedSyllabusSpaceResolver.SHARED_SYLLABUS_SPACE),
                any()
        )).thenReturn(new GeniffyDtos.BriefingResponse(
                "Shared geometry objective.",
                List.of(new GeniffyDtos.GeniffyMemory(
                        11L,
                        "Shared objective jee_advanced.geometry.triangles: Geometry Triangles.",
                        "detail",
                        "current"
                )),
                null
        ));

        SharedSyllabusContext context = service.recall();

        assertThat(context.objectives()).containsExactly(GEOMETRY_OBJECTIVE);
        ArgumentCaptor<GeniffyDtos.BriefingRequest> requestCaptor =
                ArgumentCaptor.forClass(GeniffyDtos.BriefingRequest.class);
        verify(client).briefing(
                eq(SharedSyllabusSpaceResolver.SHARED_SYLLABUS_SPACE),
                requestCaptor.capture()
        );
        assertThat(requestCaptor.getValue()).isEqualTo(new GeniffyDtos.BriefingRequest(
                SharedSyllabusContextService.SHARED_BRIEFING_CUE,
                SharedSyllabusContextService.BRIEFING_PROJECT,
                SharedSyllabusContextService.BRIEFING_BUDGET_CHARS
        ));
    }

    @Test
    void nullMalformedEmptyAndUnmatchableResponsesReturnEmptyContext() {
        when(client.briefing(
                eq(SharedSyllabusSpaceResolver.SHARED_SYLLABUS_SPACE),
                any()
        )).thenReturn(null)
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "malformed",
                        Arrays.asList(
                                null,
                                new GeniffyDtos.GeniffyMemory(1L, null, "detail", "current"),
                                new GeniffyDtos.GeniffyMemory(2L, "   ", "detail", "current")
                        ),
                        null
                ))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "unmatched",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                3L,
                                "Student enjoys solving music puzzles.",
                                "detail",
                                "current"
                        )),
                        null
                ));

        assertThat(service.recall().isEmpty()).isTrue();
        assertThat(service.recall().isEmpty()).isTrue();
        assertThat(service.recall().isEmpty()).isTrue();
    }

    @Test
    void providerAndRuntimeFailuresReturnEmptyContext() {
        when(client.briefing(
                eq(SharedSyllabusSpaceResolver.SHARED_SYLLABUS_SPACE),
                any()
        )).thenThrow(new GeniffyException(
                503,
                "req-shared-secret",
                "sensitive shared detail",
                null
        ))
                .thenThrow(new IllegalStateException("GENIFFY_API_KEY is not configured"));

        assertThat(service.recall().isEmpty()).isTrue();
        assertThat(service.recall().isEmpty()).isTrue();
    }
}
