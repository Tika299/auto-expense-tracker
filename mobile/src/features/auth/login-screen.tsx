import { useState } from "react";
import {
    ActivityIndicator,
    Pressable,
    StyleSheet,
    Text,
    TextInput,
    View,
} from "react-native";

import { login } from "./auth.api";
import { saveAccessToken } from "./token-store";

type Props = {
    onLoggedIn: () => void;
};

export default function LoginScreen({ onLoggedIn }: Props) {
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [busy, setBusy] = useState(false);
    const [errorMessage, setErrorMessage] = useState<string | null>(null);

    async function handleLogin() {
        if (!email.trim() || !password) {
            setErrorMessage("Vui lòng nhập email và mật khẩu.");
            return;
        }

        setBusy(true);
        setErrorMessage(null);

        try {
            const result = await login(email, password);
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

    return (
        <View style={styles.container}>
            <Text style={styles.title}>Đăng nhập</Text>
            <Text style={styles.description}>
                Đăng nhập bằng tài khoản Auto Expense Tracker.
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

            {errorMessage ? (
                <Text style={styles.error}>{errorMessage}</Text>
            ) : null}

            <Pressable
                disabled={busy}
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