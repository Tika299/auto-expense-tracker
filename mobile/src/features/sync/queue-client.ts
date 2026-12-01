import NotificationListener from "../../../modules/notification-listener/src/NotificationListenerModule";
import type {
    QueueCompletionOutcome,
    QueuedObservation,
} from "../../../modules/notification-listener/src/NotificationListener.types";

export const queueClient = {
    recoverStale(): Promise<number> {
        return NotificationListener.recoverStaleSendingAsync();
    },

    claim(limit: number): Promise<QueuedObservation[]> {
        return NotificationListener.claimQueueBatchAsync(limit);
    },

    complete(
        item: QueuedObservation,
        outcome: QueueCompletionOutcome,
    ): Promise<boolean> {
        return NotificationListener.completeQueueItemAsync(
            item.id,
            item.attemptCount,
            outcome,
        );
    },
};