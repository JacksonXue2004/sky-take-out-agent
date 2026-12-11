
export const API_BASE_URL = import.meta.env.VITE_API_URL || '';

// The API runs on a free Render instance that sleeps after 15 idle minutes and takes about a minute and a
// half to wake (79-89 s measured on 2026-12-10). Wait long enough for that, but stay under the 120 s at
// which Vercel's rewrite gives up.
export const API_CONFIG = {
  timeout: 110000,
  wakeNoticeAfterMs: 4000,
  sleepsAfterIdleMs: 15 * 60 * 1000,
};


export const TOKEN_KEY = 'token';
export const TOKEN_HEADER = 'authentication';
export const USER_KEY = 'user';

export const getToken = () => {
  if (typeof window === 'undefined') return null;
  return localStorage.getItem(TOKEN_KEY);
};

export const setToken = (token: string) => {
  if (typeof window === 'undefined') return;
  localStorage.setItem(TOKEN_KEY, token);
};

export const removeToken = () => {
  if (typeof window === 'undefined') return;
  localStorage.removeItem(TOKEN_KEY);
};

export const isAuthenticated = () => {
  return !!getToken();
};
