import type {
    QueueCompletionOutcome,
    QueuedObservation,
} from "../../../modules/notification-listener/src/NotificationListener.types";
import { queueClient } from "./queue-client";
import { nextRetryAt } from "./retry-policy";
import type { SyncContext } from "./sync-context";

export type ItemResult = {
    outcome: QueueCompletionOutcome;
    stop?: boolean;
};

export type SyncDependencies = {
    preflight: () => Promise<SyncContext>;
    processItem: (
        item: QueuedObservation,
        context: SyncContext,
    ) => Promise<ItemResult>;
};

export type SyncRunResult = {
    processed: number;
    reason: "EMPTY" | "STOPPED" | "STALE_RESPONSE";
};


let activeRun: Promise<SyncRunResult> | null = null;

async function run(deps: SyncDependencies): Promise<SyncRunResult> {
    // P2.2 sẽ cung cấp kiểm tra user, token, URL, mạng và ví ở đây.
    const context = await deps.preflight();
    await queueClient.recoverStale();

    let processed = 0;

    while (true) {
        const [item] = await queueClient.claim(1);

        if (!item) {
            return { processed, reason: "EMPTY" };
        }

        let result: ItemResult;

        try {
            result = await deps.processItem(item, context);
        } catch {
            result = {
                outcome: {
                    status: "RETRY_WAIT",
                    nextAttemptAt: nextRetryAt(item.attemptCount),
                    errorCode: "UNEXPECTED_SYNC_ERROR",
                },
                stop: true,
            };
        }

        const completed = await queueClient.complete(item, result.outcome);

        if (!completed) {
            return { processed, reason: "STALE_RESPONSE" };
        }

        processed += 1;

        if (result.stop) {
            return { processed, reason: "STOPPED" };
        }
    }
}

export function runSyncOnce(
    deps: SyncDependencies,
): Promise<SyncRunResult> {
    if (activeRun) {
        return activeRun;
    }

    const work = run(deps).finally(() => {
        activeRun = null;
    });

    activeRun = work;
    return work;
}