import { useState } from "react";
import {
  ActivityIndicator,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";

import NotificationListener from "../../../modules/notification-listener/src/NotificationListenerModule";
import { getCurrentUser, login } from "./auth.api";
import { getQueueOwnerId, saveQueueOwnerId } from "./queue-owner";
import { saveAccessToken } from "./token-store";
import { fetchWallets } from "../wallet-mapping/wallet.api";

type Props = {
  onLoggedIn: () => void;
  notice?: string | null;
};

type PendingLegacyLogin = {
  userId: string;
  email: string;
  accessToken: string;
};

export default function LoginScreen({ onLoggedIn, notice }: Props) {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [pendingLegacyLogin, setPendingLegacyLogin] =
    useState<PendingLegacyLogin | null>(null);

  async function handleLogin() {
    if (!email.trim() || !password) {
      setErrorMessage("Vui lòng nhập email và mật khẩu.");
      return;
    }

    setBusy(true);
    setErrorMessage(null);

    try {
      const result = await login(email, password);
      const user = await getCurrentUser(result.accessToken);

      if (user.id !== result.user.id) {
        throw new Error("Thông tin tài khoản đăng nhập không khớp.");
      }

      const ownerId = await getQueueOwnerId();

      if (ownerId && ownerId !== user.id) {
        throw new Error(
          "Điện thoại còn thông báo của tài khoản khác. " +
            "Hãy đăng nhập lại tài khoản đã sử dụng trên điện thoại này.",
        );
      }

      if (!ownerId) {
        const [counts, mappings] = await Promise.all([
          NotificationListener.getQueueCountsAsync(),
          NotificationListener.getWalletMappingsAsync(),
        ]);

        const hasLocalData =
          Object.values(counts).some((count) => count > 0) ||
          Object.keys(mappings).length > 0;

        if (hasLocalData) {
          const wallets = await fetchWallets(result.accessToken);

          const hasUnknownWallet = Object.values(mappings).some(
            (walletId) => !wallets.some((wallet) => wallet.id === walletId),
          );

          if (hasUnknownWallet) {
            throw new Error(
              "Có ví đã liên kết trên điện thoại không thuộc tài khoản này. " +
                "Hãy đăng nhập đúng tài khoản đã sử dụng trước đó.",
            );
          }

          setPendingLegacyLogin({
            userId: user.id,
            email: user.email,
            accessToken: result.accessToken,
          });
          return;
        }

        await saveQueueOwnerId(user.id);
      }

      await saveAccessToken(result.accessToken);
      onLoggedIn();
    } catch (error) {
      setErrorMessage(
        error instanceof Error ? error.message : "Không thể đăng nhập.",
      );
    } finally {
      setBusy(false);
    }
  }

  async function confirmLegacyLogin() {
    const pending = pendingLegacyLogin;
    if (!pending) return;

    setBusy(true);
    setErrorMessage(null);

    try {
      // Kiểm tra lại vì token có thể đã hết hạn lúc người dùng đọc màn hình.
      const user = await getCurrentUser(pending.accessToken);
      if (user.id !== pending.userId) {
        throw new Error("Tài khoản xác nhận không khớp.");
      }

      const ownerId = await getQueueOwnerId();
      if (ownerId && ownerId !== user.id) {
        throw new Error("Hàng đợi đã thuộc tài khoản khác.");
      }

      // Kiểm tra lại ánh xạ ví ngay trước khi nhận dữ liệu cũ.
      const mappings = await NotificationListener.getWalletMappingsAsync();
      const wallets = await fetchWallets(pending.accessToken);
      const hasUnknownWallet = Object.values(mappings).some(
        (walletId) => !wallets.some((wallet) => wallet.id === walletId),
      );

      if (hasUnknownWallet) {
        throw new Error(
          "Ví đã liên kết không thuộc tài khoản này. Không thể xác nhận.",
        );
      }

      await saveQueueOwnerId(user.id);
      await saveAccessToken(pending.accessToken);
      setPendingLegacyLogin(null);
      onLoggedIn();
    } catch (error) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : "Không thể xác nhận dữ liệu cũ.",
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <View style={styles.container}>
      <Text style={styles.title}>Đăng nhập</Text>
      <Text style={styles.description}>
        Đăng nhập bằng tài khoản Auto Expense Tracker.
        {notice ? <Text style={styles.error}>{notice}</Text> : null}
      </Text>

      <TextInput
        autoCapitalize="none"
        autoComplete="email"
        keyboardType="email-address"
        onChangeText={setEmail}
        placeholder="Email"
        style={styles.input}
        value={email}
      />

      <TextInput
        autoCapitalize="none"
        autoComplete="current-password"
        onChangeText={setPassword}
        onSubmitEditing={() => {
          void handleLogin();
        }}
        placeholder="Mật khẩu"
        secureTextEntry
        style={styles.input}
        value={password}
      />

      {errorMessage ? <Text style={styles.error}>{errorMessage}</Text> : null}

      {pendingLegacyLogin ? (
        <View style={{ gap: 12 }}>
          <Text style={styles.description}>
            Điện thoại đang lưu thông báo và liên kết ví. Xác nhận toàn bộ dữ
            liệu đang lưu thuộc tài khoản {pendingLegacyLogin.email}?
          </Text>

          <Pressable
            disabled={busy}
            onPress={() => void confirmLegacyLogin()}
            style={[styles.button, busy && styles.disabled]}
          >
            <Text style={styles.buttonText}>Đúng, dùng tài khoản này</Text>
          </Pressable>

          <Pressable
            disabled={busy}
            onPress={() => setPendingLegacyLogin(null)}
          >
            <Text style={styles.description}>Hủy, chọn tài khoản khác</Text>
          </Pressable>
        </View>
      ) : null}

      <Pressable
        disabled={busy || pendingLegacyLogin !== null}
        onPress={() => {
          void handleLogin();
        }}
        style={[styles.button, busy && styles.disabled]}
      >
        {busy ? (
          <ActivityIndicator color="#fff" />
        ) : (
          <Text style={styles.buttonText}>Đăng nhập</Text>
        )}
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    justifyContent: "center",
    padding: 24,
    gap: 16,
    backgroundColor: "#f3f4f6",
  },
  title: {
    fontSize: 28,
    fontWeight: "700",
    color: "#111827",
  },
  description: {
    color: "#4b5563",
  },
  input: {
    minHeight: 52,
    borderWidth: 1,
    borderColor: "#d1d5db",
    borderRadius: 10,
    paddingHorizontal: 14,
    backgroundColor: "#fff",
  },
  button: {
    minHeight: 52,
    borderRadius: 10,
    alignItems: "center",
    justifyContent: "center",
    backgroundColor: "#2563eb",
  },
  buttonText: {
    color: "#fff",
    fontWeight: "700",
  },
  disabled: {
    opacity: 0.6,
  },
  error: {
    color: "#b91c1c",
  },
});
