import { defineStore } from 'pinia';
import { ref, computed } from 'vue';
import { api, setAuthCookie, clearAuthCookie, TOKEN_KEY, type User, type RegisterPayload } from '@/api';

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_KEY) || '');
  const user = ref<User | null>(null);
  const loading = ref(false);

  const isLoggedIn = computed(() => Boolean(token.value));
  const isAdmin = computed(() => user.value?.role === 'ADMIN' || user.value?.role === 'SUPER_ADMIN');
  const isSuperAdmin = computed(() => user.value?.role === 'SUPER_ADMIN');

  function apply(payload: { token: string; user: User }) {
    token.value = payload.token;
    user.value = payload.user;
    localStorage.setItem(TOKEN_KEY, payload.token);
    setAuthCookie(payload.token);
  }

  async function login(account: string, password: string) {
    loading.value = true;
    try {
      apply(await api.login(account, password));
    } finally {
      loading.value = false;
    }
  }

  async function register(payload: RegisterPayload) {
    loading.value = true;
    try {
      apply(await api.register(payload));
    } finally {
      loading.value = false;
    }
  }

  /** Completes a third-party SSO login using the one-time code from the callback URL. */
  async function loginWithSso(code: string) {
    loading.value = true;
    try {
      apply(await api.ssoExchange(code));
    } finally {
      loading.value = false;
    }
  }

  async function fetchMe() {
    if (!token.value) return null;
    user.value = await api.me();
    return user.value;
  }

  function logout() {
    token.value = '';
    user.value = null;
    localStorage.removeItem(TOKEN_KEY);
    clearAuthCookie();
  }

  return { token, user, loading, isLoggedIn, isAdmin, isSuperAdmin, login, register, loginWithSso, fetchMe, logout };
});
