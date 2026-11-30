import type { QueuedObservation } from "../../../modules/notification-listener/src/NotificationListener.types";

export function parseQueuePayload(
  item: QueuedObservation,
):
  | { ok: true; value: Record<string, unknown> }
  | { ok: false; errorCode: "INVALID_RAW_PAYLOAD_JSON" } {
  try {
    const value: unknown = JSON.parse(item.rawPayloadJson);

    if (value !== null && typeof value === "object" && !Array.isArray(value)) {
      return { ok: true, value: value as Record<string, unknown> };
    }
  } catch {
    // Trả mã lỗi cố định bên dưới.
  }

  return { ok: false, errorCode: "INVALID_RAW_PAYLOAD_JSON" };
}
