package com.mistakemap.attempt;

import com.mistakemap.catalog.Question;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class DeterministicMisconceptionAnalyzer implements MisconceptionAnalyzer {

    @Override
    public Optional<String> analyze(
            Question question,
            String submittedAnswer,
            String reasoning,
            boolean correct
    ) {
        if (correct) {
            return Optional.empty();
        }
        return Optional.ofNullable(question.getPrimaryMisconceptionKey())
                .filter(key -> !key.isBlank());
    }
}
