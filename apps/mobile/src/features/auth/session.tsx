import * as SecureStore from 'expo-secure-store';
import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { AppState } from 'react-native';

const storageKey = 'field-service-session';

interface SessionUser {
  id: string;
  displayName: string;
  role: 'technician' | 'manager';
  companyId: string | null;
}

export interface LoginResponse {
  accessToken: string;
  expiresIn: number;
  user?: SessionUser;
  technician?: Pick<SessionUser, 'id' | 'displayName'>;
}

type Session = { accessToken: string; user: SessionUser; expiresAt: number };

function readUser({ user, technician }: Pick<LoginResponse, 'user' | 'technician'>): SessionUser | null {
  if (user) {
    const hasCompany = typeof user.companyId === 'string' && user.companyId.length > 0;
    const validRole = (user.role === 'manager' && hasCompany) ||
      (user.role === 'technician' && (hasCompany || user.companyId === null));
    return typeof user.id === 'string' && typeof user.displayName === 'string' && validRole ? user : null;
  }
  if (typeof technician?.id === 'string' && typeof technician.displayName === 'string') {
    return { id: technician.id, displayName: technician.displayName, role: 'technician', companyId: null };
  }
  return null;
}

const SessionContext = createContext<{
  session: Session | null | undefined;
  saveSession: (login: LoginResponse) => Promise<void>;
  signOut: () => Promise<void>;
} | null>(null);

export function SessionProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>();
  const pendingSignOut = useRef<Promise<void> | null>(null);

  useEffect(() => {
    let active = true;

    async function restore() {
      let restored: Session | null = null;
      try {
        const value = await SecureStore.getItemAsync(storageKey);
        if (value) {
          const saved = JSON.parse(value) as (Partial<Session> & Pick<LoginResponse, 'technician'>) | null;
          const user = saved && readUser(saved);
          if (typeof saved?.accessToken === 'string' && typeof saved.expiresAt === 'number' &&
              saved.expiresAt > Date.now() && user) {
            restored = { accessToken: saved.accessToken, expiresAt: saved.expiresAt, user };
          } else {
            await SecureStore.deleteItemAsync(storageKey);
          }
        }
      } catch {
        // A session that cannot be restored requires a new sign-in.
      }
      if (active) setSession(restored);
    }

    void restore();
    return () => { active = false; };
  }, []);

  async function saveSession(login: LoginResponse) {
    const user = readUser(login);
    if (!user) throw new Error('Invalid signed-in account');
    const next = { accessToken: login.accessToken, user, expiresAt: Date.now() + login.expiresIn * 1_000 };
    await pendingSignOut.current?.catch(() => {});
    await SecureStore.setItemAsync(storageKey, JSON.stringify(next));
    setSession(next);
  }

  const signOut = useCallback(() => {
    pendingSignOut.current ??= SecureStore.deleteItemAsync(storageKey)
      .then(() => setSession(null))
      .finally(() => { pendingSignOut.current = null; });
    return pendingSignOut.current;
  }, []);

  useEffect(() => {
    if (!session) return;
    const { expiresAt } = session;
    let timer: ReturnType<typeof setTimeout> | undefined;

    function checkExpiry() {
      clearTimeout(timer);
      const remaining = expiresAt - Date.now();
      if (remaining > 0) {
        timer = setTimeout(checkExpiry, remaining);
        return;
      }

      setSession((current) => current === session ? null : current);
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
  }, [session, signOut]);

  return <SessionContext.Provider value={{ session, saveSession, signOut }}>{children}</SessionContext.Provider>;
}

export function useSession() {
  const value = useContext(SessionContext);
  if (!value) throw new Error('useSession requires SessionProvider');
  return value;
}
