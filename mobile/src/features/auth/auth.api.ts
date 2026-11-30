export type LoginResponse = {
  user: {
    id: string;
    email: string;
    createdAt: string;
  };
  accessToken: string;
};

export async function login(
  email: string,
  password: string,
): Promise<LoginResponse> {
  const baseUrl = process.env.EXPO_PUBLIC_API_BASE_URL;

  if (!baseUrl) {
    throw new Error("Chưa cấu hình địa chỉ backend.");
  }

  let response: Response;

  try {
    response = await fetch(`${baseUrl}/auth/login`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        email: email.trim().toLowerCase(),
        password,
      }),
    });
  } catch {
    throw new Error(
      "Không kết nối được backend. Kiểm tra server và adb reverse.",
    );
  }

  if (response.status === 401) {
    throw new Error("Email hoặc mật khẩu không đúng.");
  }

  if (!response.ok) {
    throw new Error(`Đăng nhập thất bại (HTTP ${response.status}).`);
  }

  const result = (await response.json()) as LoginResponse;

  if (!result.accessToken || !result.user?.id) {
    throw new Error("Phản hồi đăng nhập không hợp lệ.");
  }

  return result;
}

export type CurrentUser = {
  id: string;
  email: string;
};

export class AuthRequiredError extends Error {
  constructor() {
    super("Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.");
    this.name = "AuthRequiredError";
  }
}

export async function getCurrentUser(
  accessToken: string,
): Promise<CurrentUser> {
  const baseUrl = process.env.EXPO_PUBLIC_API_BASE_URL;
  if (!baseUrl) throw new Error("Chưa cấu hình địa chỉ backend.");

  const response = await fetch(`${baseUrl}/auth/me`, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });

  if (response.status === 401) {
    throw new AuthRequiredError();
  }
  if (!response.ok) {
    throw new Error(`Không xác minh được tài khoản (HTTP ${response.status}).`);
  }

  const user: unknown = await response.json();
  if (
    typeof user !== "object" ||
    user === null ||
    !("id" in user) ||
    typeof user.id !== "string"
  ) {
    throw new Error("Thông tin tài khoản không hợp lệ.");
  }

  return user as CurrentUser;
}