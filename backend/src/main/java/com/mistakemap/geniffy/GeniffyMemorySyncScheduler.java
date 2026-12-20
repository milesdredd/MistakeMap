package com.mistakemap.geniffy;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Lazy(false)
@ConditionalOnProperty(
        prefix = "geniffy.sync",
        name = "scheduler-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class GeniffyMemorySyncScheduler {

    private static final int BATCH_SIZE = 25;
    private static final Logger logger =
            LoggerFactory.getLogger(GeniffyMemorySyncScheduler.class);

    private final GeniffyMemorySyncRepository syncRepository;
    private final GeniffyMemoryService memoryService;

    public GeniffyMemorySyncScheduler(
            @Lazy GeniffyMemorySyncRepository syncRepository,
            @Lazy GeniffyMemoryService memoryService
    ) {
        this.syncRepository = syncRepository;
        this.memoryService = memoryService;
    }

    @Scheduled(
            fixedDelayString = "${geniffy.sync.interval-ms:30000}",
            initialDelayString = "${geniffy.sync.initial-delay-ms:30000}"
    )
    public void retryPendingWrites() {
        List<Long> pendingIds = syncRepository.findRetryableIds(
                GeniffyMemorySyncStatus.PENDING,
                GeniffyMemoryService.MAX_SYNC_ATTEMPTS,
                PageRequest.of(0, BATCH_SIZE)
        );
        for (Long misconceptionId : pendingIds) {
            try {
                memoryService.saveConfirmedMisconception(misconceptionId);
            } catch (RuntimeException exception) {
                logger.warn(
                        "Geniffy memory retry batch could not process confirmed misconception {} ({})",
                        misconceptionId,
                        exception.getClass().getSimpleName()
                );
            }
        }
    }
}
