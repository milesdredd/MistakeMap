package com.mistakemap.geniffy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mistakemap.auth.AppUser;
import org.junit.jupiter.api.Test;

class GeniffySpaceResolverTest {

    private final GeniffySpaceResolver resolver = new GeniffySpaceResolver();

    @Test
    void resolvesDeterministicStudentSpaceFromInternalId() {
        assertThat(resolver.resolve(1L)).isEqualTo("student_1");
        assertThat(resolver.resolve(42L)).isEqualTo("student_42");

        AppUser student = mock(AppUser.class);
        when(student.getId()).thenReturn(7L);
        assertThat(resolver.resolve(student)).isEqualTo("student_7");
    }

    @Test
    void rejectsMissingOrInvalidIdentity() {
        assertThatThrownBy(() -> resolver.resolve((Long) null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(0L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(-3L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve((AppUser) null))
                .isInstanceOf(IllegalArgumentException.class);

        AppUser withoutId = mock(AppUser.class);
        when(withoutId.getId()).thenReturn(null);
        assertThatThrownBy(() -> resolver.resolve(withoutId))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
