import { AuthRequiredError, getCurrentUser } from "./auth.api";
import { getQueueOwnerId } from "./queue-owner";
import { getAccessToken } from "./token-store";

export class QueueOwnerMismatchError extends Error {
    constructor() {
        super(
            "Tài khoản đăng nhập không khớp với hàng đợi trên điện thoại. " +
            "Hãy đăng nhập đúng tài khoản.",
        );
        this.name = "QueueOwnerMismatchError";
    }
}

export async function requireQueueOwner(): Promise<{
    accessToken: string;
    userId: string;
}> {
    const accessToken = await getAccessToken();

    if (!accessToken) {
        throw new AuthRequiredError();
    }

    const user = await getCurrentUser(accessToken);
    const ownerId = await getQueueOwnerId();

    if (!ownerId || ownerId !== user.id) {
        throw new QueueOwnerMismatchError();
    }

    return { accessToken, userId: user.id };
}