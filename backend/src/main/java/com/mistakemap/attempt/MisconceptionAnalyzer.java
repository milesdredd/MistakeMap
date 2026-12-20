package com.mistakemap.attempt;

import com.mistakemap.catalog.Question;
import java.util.Optional;

public interface MisconceptionAnalyzer {

    Optional<String> analyze(
            Question question,
            String submittedAnswer,
            String reasoning,
            boolean correct
    );
}
