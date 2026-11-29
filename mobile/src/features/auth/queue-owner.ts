import * as SecureStore from "expo-secure-store";

const QUEUE_OWNER_KEY = "notification_queue_owner_user_id_v1";

export function getQueueOwnerId(): Promise<string | null> {
    return SecureStore.getItemAsync(QUEUE_OWNER_KEY);
}

export function saveQueueOwnerId(userId: string): Promise<void> {
    return SecureStore.setItemAsync(QUEUE_OWNER_KEY, userId);
}