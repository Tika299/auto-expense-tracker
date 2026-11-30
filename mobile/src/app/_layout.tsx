import { useCallback, useEffect, useState } from "react";
import { DarkTheme, DefaultTheme, ThemeProvider } from "expo-router";
import * as SplashScreen from "expo-splash-screen";
import {
  ActivityIndicator,
  Pressable,
  Text,
  View,
  useColorScheme,
} from "react-native";

import { AnimatedSplashOverlay } from "@/components/animated-icon";
import AppTabs from "@/components/app-tabs";
import { AuthRequiredError, getCurrentUser } from "@/features/auth/auth.api";
import { SignOutContext } from "@/features/auth/auth-session";
import LoginScreen from "@/features/auth/login-screen";
import { getQueueOwnerId } from "@/features/auth/queue-owner";
import { getAccessToken, removeAccessToken } from "@/features/auth/token-store";

void SplashScreen.preventAutoHideAsync();

type AuthState = "checking" | "signedOut" | "signedIn" | "connectionError";

export default function RootLayout() {
  const colorScheme = useColorScheme();
  const [authState, setAuthState] = useState<AuthState>("checking");
  const [notice, setNotice] = useState<string | null>(null);

  const checkStoredSession = useCallback(async () => {
    try {
      const token = await getAccessToken();

      if (!token) {
        setNotice(null);
        setAuthState("signedOut");
        return;
      }

      const user = await getCurrentUser(token);
      const ownerId = await getQueueOwnerId();

      if (ownerId !== user.id) {
        // Token đang lưu không được phép dùng với hàng đợi này.
        await removeAccessToken();

        setNotice(
          ownerId
            ? "Phiên đăng nhập không thuộc tài khoản của hàng đợi trên điện thoại. Hãy đăng nhập đúng tài khoản."
            : "Hàng đợi chưa được gắn tài khoản. Hãy đăng nhập để xác nhận dữ liệu trên điện thoại.",
        );
        setAuthState("signedOut");
        return;
      }

      setNotice(null);
      setAuthState("signedIn");
    } catch (error) {
      if (error instanceof AuthRequiredError) {
        try {
          await removeAccessToken();
          setNotice("Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.");
          setAuthState("signedOut");
        } catch {
          setNotice("Không thể xóa phiên đã hết hạn. Hãy thử lại.");
          setAuthState("connectionError");
        }
        return;
      }

      // Mất mạng hoặc backend lỗi: giữ token và hàng đợi.
      setNotice(
        "Không xác minh được tài khoản với backend. Kiểm tra kết nối rồi thử lại.",
      );
      setAuthState("connectionError");
    }
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => {
      void checkStoredSession();
    }, 0);

    return () => clearTimeout(timer);
  }, [checkStoredSession]);

  async function signOut() {
    await removeAccessToken();
    setNotice(null);
    setAuthState("signedOut");
  }

  return (
    <ThemeProvider value={colorScheme === "dark" ? DarkTheme : DefaultTheme}>
      <AnimatedSplashOverlay />

      {authState === "checking" ? (
        <View
          style={{
            flex: 1,
            alignItems: "center",
            justifyContent: "center",
          }}
        >
          <ActivityIndicator />
        </View>
      ) : authState === "connectionError" ? (
        <View
          style={{
            flex: 1,
            justifyContent: "center",
            padding: 24,
            gap: 16,
          }}
        >
          <Text>{notice}</Text>
          <Pressable
            accessibilityRole="button"
            onPress={() => {
              setAuthState("checking");
              void checkStoredSession();
            }}
          >
            <Text style={{ color: "#2563eb", fontWeight: "700" }}>Thử lại</Text>
          </Pressable>
        </View>
      ) : authState === "signedOut" ? (
        <LoginScreen
          notice={notice}
          onLoggedIn={() => {
            setNotice(null);
            setAuthState("signedIn");
          }}
        />
      ) : (
        <SignOutContext.Provider value={signOut}>
          <AppTabs />
        </SignOutContext.Provider>
      )}
    </ThemeProvider>
  );
}
