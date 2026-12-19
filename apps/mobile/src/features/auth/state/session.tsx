import { useFocusEffect } from 'expo-router';
import * as SecureStore from 'expo-secure-store';
import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { AppState } from 'react-native';
import type { AuthenticatedRequestOptions } from '../../../shared/api';
import { storedSessionSchema, type LoginResponse, type Session } from '../model/session';

const storageKey = 'field-service-session';

type ActiveSession = Session & { signal: AbortSignal };

const SessionContext = createContext<{
  session: ActiveSession | null | undefined;
  saveSession: (login: LoginResponse) => Promise<void>;
  signOut: () => Promise<void>;
} | null>(null);

export function SessionProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<ActiveSession | null>();
  const lifetime = useRef<AbortController | null>(null);
  const pendingSignOut = useRef<Promise<void> | null>(null);

  const replaceSession = useCallback((next: Session | null) => {
    lifetime.current?.abort();
    const controller = next ? new AbortController() : null;
    lifetime.current = controller;
    setSession(next && controller ? { ...next, signal: controller.signal } : null);
  }, []);

  useEffect(() => {
    let active = true;

    async function restore() {
      let restored: Session | null = null;
      try {
        const value = await SecureStore.getItemAsync(storageKey);
        if (value) {
          const saved = storedSessionSchema.safeParse(JSON.parse(value));
          if (saved.success && saved.data.expiresAt > Date.now()) {
            restored = saved.data;
          } else {
            await SecureStore.deleteItemAsync(storageKey);
          }
        }
      } catch {
        // A session that cannot be restored requires a new sign-in.
      }
      if (active) replaceSession(restored);
    }

    void restore();
    return () => { active = false; };
  }, [replaceSession]);

  async function saveSession({ accessToken, user, expiresIn }: LoginResponse) {
    const next = { accessToken, user, expiresAt: Date.now() + expiresIn * 1_000 };
    await pendingSignOut.current?.catch(() => {});
    await SecureStore.setItemAsync(storageKey, JSON.stringify(next));
    replaceSession(next);
  }

  const signOut = useCallback(() => {
    pendingSignOut.current ??= SecureStore.deleteItemAsync(storageKey)
      .then(() => replaceSession(null))
      .finally(() => { pendingSignOut.current = null; });
    return pendingSignOut.current;
  }, [replaceSession]);

  useEffect(() => {
    if (!session) return;
    const { expiresAt, signal } = session;
    let timer: ReturnType<typeof setTimeout> | undefined;

    function checkExpiry() {
      clearTimeout(timer);
      if (signal.aborted) return;
      const remaining = expiresAt - Date.now();
      if (remaining > 0) {
        timer = setTimeout(checkExpiry, Math.min(remaining, 2_147_483_647));
        return;
      }

      replaceSession(null);
      // Restore checks the expiration again if clearing SecureStore fails.
      void signOut().catch(() => {});
    }

    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') checkExpiry();
    });
    checkExpiry();

    return () => {
      clearTimeout(timer);
      subscription.remove();
    };
  }, [session, signOut, replaceSession]);

  return <SessionContext.Provider value={{ session, saveSession, signOut }}>{children}</SessionContext.Provider>;
}

export function useSession() {
  const value = useContext(SessionContext);
  if (!value) throw new Error('useSession requires SessionProvider');
  return value;
}

export function useSessionFocusEffect(effect: (options: AuthenticatedRequestOptions) => void | (() => void)) {
  const { session } = useSession();

  useFocusEffect(useCallback(() => {
    if (!session || session.signal.aborted) return;
    const controller = new AbortController();
    const abort = () => controller.abort();
    session.signal.addEventListener('abort', abort);
    const cleanup = effect({ accessToken: session.accessToken, signal: controller.signal });

    return () => {
      abort();
      session.signal.removeEventListener('abort', abort);
      cleanup?.();
    };
  }, [session, effect]));
}
