const INITIAL_DELAY_MS = 30_000;
const MAX_DELAY_MS = 60 * 60_000;

export function nextRetryAt(
    attemptCount: number,
    nowMs = Date.now(),
): string {
    const exponent = Math.max(0, Math.min(attemptCount - 1, 30));
    const delayMs = Math.min(
        INITIAL_DELAY_MS * 2 ** exponent,
        MAX_DELAY_MS,
    );

    return new Date(nowMs + delayMs).toISOString();
}