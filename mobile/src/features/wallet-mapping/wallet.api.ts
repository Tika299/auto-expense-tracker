import { getAccessToken } from "@/features/auth/token-store";

import type { Wallet } from "./wallet.types";

export class SessionExpiredError extends Error {
    constructor() {
        super("Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.");
        this.name = "SessionExpiredError";
    }
}

export async function fetchWallets(
    accessTokenOverride?: string,
): Promise<Wallet[]> {
    const baseUrl = process.env.EXPO_PUBLIC_API_BASE_URL;

    if (!baseUrl) {
        throw new Error("Chưa cấu hình địa chỉ backend.");
    }

    const accessToken = accessTokenOverride ?? (await getAccessToken());

    if (!accessToken) {
        throw new SessionExpiredError();
    }

    let response: Response;

    try {
        response = await fetch(`${baseUrl}/wallets`, {
            headers: {
                Authorization: `Bearer ${accessToken}`,
            },
        });
    } catch {
        throw new Error(
            "Không kết nối được backend. Kiểm tra server và adb reverse.",
        );
    }

    if (response.status === 401) {
        throw new SessionExpiredError();
    }

    if (!response.ok) {
        throw new Error(`Không tải được danh sách ví (HTTP ${response.status}).`);
    }

    const result: unknown = await response.json();

    if (!Array.isArray(result)) {
        throw new Error("Danh sách ví trả về không hợp lệ.");
    }

    return (result as Wallet[]).filter((wallet) => !wallet.isArchived);
}
