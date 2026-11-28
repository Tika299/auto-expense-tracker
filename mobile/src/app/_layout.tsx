import { useEffect, useState } from "react";
import { DarkTheme, DefaultTheme, ThemeProvider } from "expo-router";
import * as SplashScreen from "expo-splash-screen";
import { ActivityIndicator, View, useColorScheme } from "react-native";

import { AnimatedSplashOverlay } from "@/components/animated-icon";
import AppTabs from "@/components/app-tabs";
import { SignOutContext } from "@/features/auth/auth-session";
import LoginScreen from "@/features/auth/login-screen";
import { getAccessToken, removeAccessToken } from "@/features/auth/token-store";

void SplashScreen.preventAutoHideAsync();

type AuthState = "checking" | "signedOut" | "signedIn";

export default function RootLayout() {
  const colorScheme = useColorScheme();
  const [authState, setAuthState] = useState<AuthState>("checking");

  async function signOut() {
    await removeAccessToken();
    setAuthState("signedOut");
  }

  useEffect(() => {
    let active = true;

    void getAccessToken()
      .then((token) => {
        if (active) {
          setAuthState(token ? "signedIn" : "signedOut");
        }
      })
      .catch(() => {
        if (active) {
          setAuthState("signedOut");
        }
      });

    return () => {
      active = false;
    };
  }, []);

  return (
    <ThemeProvider
      value={colorScheme === "dark" ? DarkTheme : DefaultTheme}
    >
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
      ) : authState === "signedOut" ? (
        <LoginScreen onLoggedIn={() => setAuthState("signedIn")} />
      ) : (
        <SignOutContext.Provider value={signOut}>
          <AppTabs />
        </SignOutContext.Provider>
      )}
    </ThemeProvider>
  );
}
