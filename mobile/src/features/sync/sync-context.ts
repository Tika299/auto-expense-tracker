import NotificationListener from "../../../modules/notification-listener/src/NotificationListenerModule";
import type { NotificationSource } from "../../../modules/notification-listener/src/NotificationListener.types";
import { requireQueueOwner } from "../auth/require-queue-owner";
import { fetchWallets } from "../wallet-mapping/wallet.api";
import type { Wallet } from "../wallet-mapping/wallet.types";

export type SyncContext = {
    accessToken: string;
    walletIds: Partial<Record<NotificationSource, string>>;
};

const expectedWalletType: Record<NotificationSource, Wallet["type"]> = {
    VIETCOMBANK: "BANK",
    MBBANK: "BANK",
    MOMO: "EWALLET",
};

export async function prepareSyncContext(): Promise<SyncContext> {
    const baseUrl = process.env.EXPO_PUBLIC_API_BASE_URL?.trim();

    if (!baseUrl) {
        throw new Error("Chưa cấu hình địa chỉ backend.");
    }

    const url = new URL(baseUrl);
    if (url.protocol !== "http:" && url.protocol !== "https:") {
        throw new Error("Địa chỉ backend không hợp lệ.");
    }

    // requireQueueOwner kiểm tra token, gọi /auth/me và so user.id
    // với chủ sở hữu hàng đợi. Lỗi ở đây xảy ra trước khi claim.
    const { accessToken } = await requireQueueOwner();

    const [wallets, mappings] = await Promise.all([
        fetchWallets(accessToken),
        NotificationListener.getWalletMappingsAsync(),
    ]);

    const walletIds: SyncContext["walletIds"] = {};

    for (const source of Object.keys(expectedWalletType) as NotificationSource[]) {
        const walletId = mappings[source];
        const wallet = wallets.find((item) => item.id === walletId);

        if (wallet && wallet.type === expectedWalletType[source]) {
            walletIds[source] = wallet.id;
        }
    }

    return { accessToken, walletIds };
}