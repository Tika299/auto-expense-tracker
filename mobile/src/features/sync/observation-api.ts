import type { QueuedObservation } from "../../../modules/notification-listener/src/NotificationListener.types";
import { parseQueuePayload } from "./parse-queue-payload";

export type ObservationRequest = {
    walletId: string;
    source: QueuedObservation["source"];
    channel: QueuedObservation["channel"];
    sourceMessageId: string;
    rawText: string;
    rawPayload: Record<string, unknown>;
    observedAt: string;
};

export function buildObservationRequest(
    item: QueuedObservation,
): ObservationRequest {
    const payload = parseQueuePayload(item);

    if (!payload.ok) {
        throw new Error(payload.errorCode);
    }

    return {
        walletId: item.walletId,
        source: item.source,
        channel: item.channel,
        sourceMessageId: item.sourceMessageId,
        rawText: item.rawText,
        rawPayload: payload.value,
        observedAt: item.observedAt,
    };
}

export async function postObservation(
    request: ObservationRequest,
    accessToken: string,
    signal: AbortSignal,
): Promise<Response> {
    const baseUrl = process.env.EXPO_PUBLIC_API_BASE_URL;

    if (!baseUrl) {
        throw new Error("Chưa cấu hình địa chỉ backend.");
    }

    return fetch(`${baseUrl.replace(/\/+$/, "")}/observations`, {
        method: "POST",
        headers: {
            Authorization: `Bearer ${accessToken}`,
            "Content-Type": "application/json",
        },
        body: JSON.stringify(request),
        signal,
    });
}

export async function postObservationWithTimeout(
    request: ObservationRequest,
    accessToken: string,
    timeoutMs = 15_000,
): Promise<Response> {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);

    try {
        return await postObservation(request, accessToken, controller.signal);
    } finally {
        clearTimeout(timer);
    }
}