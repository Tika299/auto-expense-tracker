import { useCallback, useEffect, useState } from "react";
import {
  ActivityIndicator,
  Alert,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from "react-native";

import NotificationListener from "../../modules/notification-listener/src/NotificationListenerModule";
import type {
  NotificationSource,
  QueueCounts,
  WalletMappings,
} from "../../modules/notification-listener/src/NotificationListener.types";
import { useSignOut } from "@/features/auth/auth-session";
import {
  fetchWallets,
  SessionExpiredError,
} from "@/features/wallet-mapping/wallet.api";
import type { Wallet } from "@/features/wallet-mapping/wallet.types";
import { AuthRequiredError } from "@/features/auth/auth.api";
import {
  QueueOwnerMismatchError,
  requireQueueOwner,
} from "@/features/auth/require-queue-owner";

const sources: {
  value: NotificationSource;
  label: string;
  walletType: Wallet["type"];
}[] = [
  { value: "VIETCOMBANK", label: "Vietcombank", walletType: "BANK" },
  { value: "MBBANK", label: "MB Bank", walletType: "BANK" },
  { value: "MOMO", label: "MoMo", walletType: "EWALLET" },
];

export default function WalletMappingScreen() {
  const signOut = useSignOut();
  const [wallets, setWallets] = useState<Wallet[]>([]);
  const [mappings, setMappings] = useState<WalletMappings>({});
  const [counts, setCounts] = useState<QueueCounts | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [sessionExpired, setSessionExpired] = useState(false);

  const refresh = useCallback(async () => {
    setLoading(true);

    try {
      const { accessToken } = await requireQueueOwner();

      const [walletList, savedMappings, queueCounts] = await Promise.all([
        fetchWallets(accessToken),
        NotificationListener.getWalletMappingsAsync(),
        NotificationListener.getQueueCountsAsync(),
      ]);

      setWallets(walletList);
      setMappings(savedMappings);
      setCounts(queueCounts);
      setErrorMessage(null);
      setSessionExpired(false);
    } catch (error) {
      setWallets([]);
      setSessionExpired(
        error instanceof SessionExpiredError ||
          error instanceof AuthRequiredError ||
          error instanceof QueueOwnerMismatchError,
      );
      setErrorMessage(
        error instanceof Error ? error.message : "Không tải được dữ liệu.",
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const initialRefreshTimeout = setTimeout(() => {
      void refresh();
    }, 0);

    return () => clearTimeout(initialRefreshTimeout);
  }, [refresh]);

  async function saveMapping(source: NotificationSource, wallet: Wallet) {
    setSaving(true);

    try {
      const { accessToken } = await requireQueueOwner();
      const currentWallets = await fetchWallets(accessToken);
      const expectedType = sources.find(
        (item) => item.value === source,
      )?.walletType;

      if (
        !expectedType ||
        !currentWallets.some(
          (item) => item.id === wallet.id && item.type === expectedType,
        )
      ) {
        throw new Error(
          "Ví được chọn không còn thuộc tài khoản này hoặc không đúng loại ví.",
        );
      }

      const result = await NotificationListener.setWalletMappingAsync(
        source,
        wallet.id,
      );

      const [savedMappings, queueCounts] = await Promise.all([
        NotificationListener.getWalletMappingsAsync(),
        NotificationListener.getQueueCountsAsync(),
      ]);

      setMappings(savedMappings);
      setCounts(queueCounts);
      setErrorMessage(null);

      Alert.alert(
        "Đã liên kết ví",
        `${result.promotedCount} thông báo đã chuyển sang trạng thái PENDING.`,
      );
    } catch (error) {
      const message = error instanceof Error ? error.message : "Hãy thử lại.";

      setErrorMessage(message);
      setSessionExpired(
        error instanceof AuthRequiredError ||
          error instanceof SessionExpiredError ||
          error instanceof QueueOwnerMismatchError,
      );
      Alert.alert("Không thể liên kết ví", message);
    } finally {
      setSaving(false);
    }
  }

  async function clearMapping(source: NotificationSource) {
    setSaving(true);
    try {
      await requireQueueOwner();
      const result = await NotificationListener.clearWalletMappingAsync(source);
      const [savedMappings, queueCounts] = await Promise.all([
        NotificationListener.getWalletMappingsAsync(),
        NotificationListener.getQueueCountsAsync(),
      ]);
      setMappings(savedMappings);
      setCounts(queueCounts);
      Alert.alert(
        "Đã gỡ liên kết",
        `${result.demotedCount} thông báo chưa gửi đã trở về WAITING_WALLET.`,
      );
    } catch (error) {
      const message = error instanceof Error ? error.message : "Hãy thử lại.";

      setErrorMessage(message);
      setSessionExpired(
        error instanceof AuthRequiredError ||
          error instanceof QueueOwnerMismatchError,
      );
      Alert.alert("Không thể gỡ liên kết", message);
    } finally {
      setSaving(false);
    }
  }

  function confirmClear(source: NotificationSource, sourceLabel: string) {
    Alert.alert(
      "Gỡ liên kết ví",
      `Gỡ ví của ${sourceLabel}? Các thông báo chưa gửi của nguồn này sẽ chờ chọn ví lại.`,
      [
        { text: "Hủy", style: "cancel" },
        {
          text: "Gỡ liên kết",
          style: "destructive",
          onPress: () => void clearMapping(source),
        },
      ],
    );
  }

  function confirmMapping(
    source: NotificationSource,
    sourceLabel: string,
    wallet: Wallet,
  ) {
    const currentWalletId = mappings[source];

    if (currentWalletId === wallet.id) {
      return;
    }

    // Bước này chỉ gắn lần đầu. Đổi ví cần xử lý riêng các item PENDING cũ.
    if (currentWalletId) {
      Alert.alert(
        "Nguồn đã có ví",
        "Chưa đổi ví tại màn hình này vì có thể có thông báo chưa gửi đang gắn với ví cũ.",
      );
      return;
    }

    Alert.alert(
      "Xác nhận liên kết",
      `Gắn thông báo ${sourceLabel} vào ví "${wallet.name}"? Các thông báo đang chờ của nguồn này sẽ chuyển sang PENDING.`,
      [
        { text: "Hủy", style: "cancel" },
        {
          text: "Liên kết",
          onPress: () => {
            void saveMapping(source, wallet);
          },
        },
      ],
    );
  }

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <Text style={styles.title}>Liên kết nguồn với ví</Text>

      <Text style={styles.description}>
        Chọn đúng ví cho từng ứng dụng ngân hàng. Chưa có thông báo nào được gửi
        lên backend tại bước này.
      </Text>

      <Pressable onPress={() => void refresh()} style={styles.refreshButton}>
        <Text style={styles.refreshText}>Tải lại danh sách ví</Text>
      </Pressable>

      {loading ? <ActivityIndicator /> : null}

      {errorMessage ? <Text style={styles.error}>{errorMessage}</Text> : null}

      {sessionExpired ? (
        <Pressable
          accessibilityRole="button"
          disabled={loading}
          onPress={() => {
            void signOut().catch(() => {
              setErrorMessage("Không thể xóa phiên cũ. Hãy thử lại.");
            });
          }}
          style={styles.refreshButton}
        >
          <Text style={styles.refreshText}>Đăng nhập lại</Text>
        </Pressable>
      ) : null}

      {!loading &&
        !sessionExpired &&
        !errorMessage &&
        sources.map((source) => {
          const currentWalletId = mappings[source.value];
          const currentWallet = wallets.find(
            (wallet) => wallet.id === currentWalletId,
          );
          const sharedWithOtherSource =
            currentWalletId &&
            Object.entries(mappings).some(
              ([mappedSource, walletId]) =>
                mappedSource !== source.value && walletId === currentWalletId,
            );
          const eligibleWallets = wallets.filter(
            (wallet) =>
              wallet.type === source.walletType &&
              !Object.entries(mappings).some(
                ([mappedSource, walletId]) =>
                  mappedSource !== source.value && walletId === wallet.id,
              ),
          );

          return (
            <View key={source.value} style={styles.card}>
              <Text style={styles.source}>{source.label}</Text>

              <Text style={styles.description}>
                Ví hiện tại:{" "}
                {currentWallet
                  ? currentWallet.name
                  : currentWalletId
                    ? "Ví đã lưu không còn trong danh sách"
                    : "Chưa chọn"}
              </Text>

              {sharedWithOtherSource ? (
                <Text style={styles.error}>
                  Ví này đang gắn với nhiều nguồn. Gỡ liên kết ở nguồn bị gắn
                  sai trước khi đồng bộ.
                </Text>
              ) : null}

              {currentWalletId ? (
                <Pressable
                  accessibilityRole="button"
                  disabled={saving}
                  onPress={() => confirmClear(source.value, source.label)}
                  style={styles.refreshButton}
                >
                  <Text style={styles.refreshText}>Gỡ liên kết ví</Text>
                </Pressable>
              ) : null}

              {eligibleWallets.length === 0 ? (
                <Text style={styles.description}>
                  Chưa có ví phù hợp trên backend.
                </Text>
              ) : (
                eligibleWallets.map((wallet) => (
                  <Pressable
                    key={wallet.id}
                    disabled={saving}
                    onPress={() =>
                      confirmMapping(source.value, source.label, wallet)
                    }
                    style={styles.walletButton}
                  >
                    <Text style={styles.walletText}>
                      {wallet.name}
                      {wallet.id === currentWalletId ? " ✓" : ""}
                    </Text>
                  </Pressable>
                ))
              )}
            </View>
          );
        })}

      <View style={styles.card}>
        <Text style={styles.source}>Hàng đợi trên thiết bị</Text>
        <Text>Chờ gắn ví: {counts?.WAITING_WALLET ?? 0}</Text>
        <Text>Sẵn sàng gửi: {counts?.PENDING ?? 0}</Text>
      </View>
      <Pressable
        accessibilityRole="button"
        onPress={() => {
          Alert.alert(
            "Đăng xuất",
            "Thông báo đang chờ và liên kết ví vẫn được giữ trên điện thoại.",
            [
              { text: "Hủy", style: "cancel" },
              {
                text: "Đăng xuất",
                onPress: () => {
                  void signOut().catch(() => {
                    setErrorMessage("Không thể đăng xuất. Hãy thử lại.");
                  });
                },
              },
            ],
          );
        }}
        style={styles.refreshButton}
      >
        <Text style={styles.refreshText}>Đăng xuất</Text>
      </Pressable>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: {
    padding: 24,
    paddingBottom: 48,
    gap: 16,
    backgroundColor: "#f3f4f6",
  },
  title: {
    fontSize: 26,
    fontWeight: "700",
    color: "#111827",
  },
  description: {
    color: "#4b5563",
    lineHeight: 21,
  },
  card: {
    padding: 18,
    borderRadius: 14,
    backgroundColor: "#fff",
    gap: 12,
  },
  source: {
    fontSize: 18,
    fontWeight: "700",
  },
  walletButton: {
    padding: 14,
    borderWidth: 1,
    borderColor: "#2563eb",
    borderRadius: 10,
  },
  walletText: {
    color: "#1d4ed8",
    fontWeight: "600",
  },
  refreshButton: {
    alignSelf: "flex-start",
    padding: 12,
    borderRadius: 10,
    backgroundColor: "#dbeafe",
  },
  refreshText: {
    color: "#1d4ed8",
    fontWeight: "600",
  },
  error: {
    color: "#b91c1c",
  },
});
