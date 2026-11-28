import { createContext, useContext } from "react";

export const SignOutContext = createContext<(() => Promise<void>) | null>(null);

export function useSignOut(): () => Promise<void> {
  const signOut = useContext(SignOutContext);

  if (!signOut) {
    throw new Error("SignOutContext is unavailable");
  }

  return signOut;
}
