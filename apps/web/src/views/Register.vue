<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { api, type PublicConfig } from '@/api';
import { useAuthStore } from '@/stores/auth';

const LOGO = 'https://pic.fatcattech.cn/imgs/2025/09/18110401.png';

declare global {
  interface Window {
    turnstile?: {
      render: (el: HTMLElement, opts: Record<string, unknown>) => string;
      reset: (id?: string) => void;
      remove: (id?: string) => void;
    };
  }
}

const router = useRouter();
const auth = useAuthStore();
const formRef = ref();
const submitting = ref(false);

const cfg = ref<PublicConfig | null>(null);
const domainText = computed(() => {
  const domains = cfg.value?.allowedEmailDomains ?? ['qq.com', '163.com', '126.com'];
  return domains.map((d) => `@${d}`).join(' / ');
});
const sending = ref(false);
const countdown = ref(0);
let timer: number | undefined;

const turnstileEl = ref<HTMLElement | null>(null);
const widgetId = ref<string | null>(null);
const turnstileToken = ref('');
const turnstileReady = ref(false);

const form = reactive({
  username: '',
  email: '',
  code: '',
  password: '',
  confirm: '',
  nickname: '',
});

const rules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{3,32}$/, message: '3-32 位字母、数字或下划线', trigger: 'blur' },
  ],
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' },
    {
      validator: (_r: unknown, value: string, cb: (e?: Error) => void) => {
        const domains = cfg.value?.allowedEmailDomains ?? [];
        if (!domains.length || !value || !value.includes('@')) return cb();
        const domain = value.split('@').pop()!.toLowerCase();
        const ok = domains.some((d) => domain === d || domain.endsWith(`.${d}`));
        return ok ? cb() : cb(new Error(`仅支持 ${domains.map((d) => `@${d}`).join(' / ')} 邮箱`));
      },
      trigger: 'blur',
    },
  ],
  code: [
    {
      validator: (_r: unknown, value: string, cb: (e?: Error) => void) => {
        if (!cfg.value?.emailCodeRequired) return cb();
        return /^\d{6}$/.test(value) ? cb() : cb(new Error('请输入邮件中的 6 位验证码'));
      },
      trigger: 'blur',
    },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 64, message: '长度 6-64 位', trigger: 'blur' },
  ],
  confirm: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_r: unknown, value: string, cb: (e?: Error) => void) =>
        value === form.password ? cb() : cb(new Error('两次输入的密码不一致')),
      trigger: 'blur',
    },
  ],
};

let scriptPromise: Promise<void> | null = null;

function loadTurnstileScript(): Promise<void> {
  if (window.turnstile) return Promise.resolve();
  if (scriptPromise) return scriptPromise;
  scriptPromise = new Promise<void>((resolve, reject) => {
    const s = document.createElement('script');
    s.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit&hl=zh-CN';
    s.async = true;
    s.defer = true;
    s.onload = () => resolve();
    s.onerror = () => reject(new Error('人机验证组件加载失败，请检查网络后刷新'));
    document.head.appendChild(s);
  });
  return scriptPromise;
}

function renderTurnstile() {
  if (!cfg.value?.turnstileEnabled || !cfg.value.turnstileSiteKey || !turnstileEl.value || !window.turnstile) return;
  if (widgetId.value) {
    window.turnstile.remove(widgetId.value);
    widgetId.value = null;
  }
  widgetId.value = window.turnstile.render(turnstileEl.value, {
    sitekey: cfg.value.turnstileSiteKey,
    theme: 'light',
    language: 'zh-cn',
    callback: (token: string) => {
      turnstileToken.value = token;
      turnstileReady.value = true;
    },
    'expired-callback': () => {
      turnstileToken.value = '';
      turnstileReady.value = false;
    },
    'error-callback': () => {
      turnstileToken.value = '';
      turnstileReady.value = false;
      ElMessage.warning('人机验证加载异常，请刷新页面重试');
    },
  });
}

function resetTurnstile() {
  turnstileToken.value = '';
  turnstileReady.value = false;
  if (widgetId.value && window.turnstile) window.turnstile.reset(widgetId.value);
}

function startCountdown(seconds: number) {
  countdown.value = seconds;
  window.clearInterval(timer);
  timer = window.setInterval(() => {
    countdown.value -= 1;
    if (countdown.value <= 0) {
      window.clearInterval(timer);
      countdown.value = 0;
    }
  }, 1000);
}

async function sendCode() {
  try {
    await formRef.value?.validateField('email');
  } catch {
    return;
  }
  if (cfg.value?.turnstileEnabled && !turnstileToken.value) {
    ElMessage.warning('请先完成下方的人机验证');
    return;
  }
  sending.value = true;
  try {
    const res = await api.sendCode(form.email.trim(), turnstileToken.value || undefined);
    ElMessage.success(res.message || '验证码已发送');
    startCountdown(res.resendSeconds || cfg.value?.codeResendSeconds || 60);
    // Turnstile tokens are single-use: mint a fresh one for the eventual /register call.
    resetTurnstile();
  } catch {
    resetTurnstile();
  } finally {
    sending.value = false;
  }
}

async function submit() {
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  if (cfg.value?.turnstileEnabled && cfg.value.emailCodeRequired === false && !turnstileToken.value) {
    ElMessage.warning('请先完成人机验证');
    return;
  }
  submitting.value = true;
  try {
    await auth.register({
      username: form.username.trim(),
      email: form.email.trim(),
      password: form.password,
      nickname: form.nickname.trim() || undefined,
      code: cfg.value?.emailCodeRequired ? form.code.trim() : undefined,
      turnstileToken: turnstileToken.value || undefined,
    });
    ElMessage.success('注册成功');
    router.replace('/gallery');
  } catch {
    /* handled by the axios interceptor; the token may be stale, offer a fresh challenge */
    resetTurnstile();
  } finally {
    submitting.value = false;
  }
}

function startSso() {
  window.location.href = api.ssoAuthorizeUrl();
}

onMounted(async () => {
  try {
    cfg.value = await api.publicConfig();
  } catch {
    cfg.value = null;
  }
  if (cfg.value?.turnstileEnabled && cfg.value.turnstileSiteKey) {
    try {
      await loadTurnstileScript();
      await nextTick();
      renderTurnstile();
    } catch (e) {
      ElMessage.error((e as Error).message);
    }
  }
});

onBeforeUnmount(() => {
  window.clearInterval(timer);
  if (widgetId.value && window.turnstile) window.turnstile.remove(widgetId.value);
});
</script>

<template>
  <div class="auth">
    <div class="card">
      <div class="brand">
        <img :src="LOGO" alt="肥喵公益图床" />
        <span>肥喵公益图床</span>
      </div>
      <h2>创建账号</h2>
      <p class="muted" style="margin: 6px 0 22px">
        注册后默认获得 {{ cfg?.defaultQuotaMb ? (cfg.defaultQuotaMb / 1024).toFixed(0) : 1 }}GB 存储空间
      </p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" placeholder="登录用，3-32 位" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" placeholder="仅支持 QQ / 163 / 126 邮箱" />
          <div class="field-hint muted">仅支持 {{ domainText }} 邮箱，其他邮箱请使用奶昔 SSO 登录</div>
        </el-form-item>
        <el-form-item v-if="cfg?.emailCodeRequired" label="邮箱验证码" prop="code">
          <el-input v-model="form.code" placeholder="6 位数字验证码" maxlength="6">
            <template #append>
              <el-button
                :disabled="countdown > 0 || sending"
                :loading="sending"
                @click="sendCode"
              >
                {{ countdown > 0 ? `${countdown} 秒后重发` : '发送验证码' }}
              </el-button>
            </template>
          </el-input>
        </el-form-item>
        <el-form-item label="昵称（可选）">
          <el-input v-model="form.nickname" placeholder="显示名称" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="至少 6 位" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirm">
          <el-input v-model="form.confirm" type="password" show-password @keyup.enter="submit" />
        </el-form-item>

        <el-form-item v-if="cfg?.turnstileEnabled">
          <div class="turnstile">
            <div ref="turnstileEl" class="turnstile-box"></div>
            <span class="muted turnstile-hint">
              {{ turnstileReady ? '人机验证已通过' : '请完成下方人机验证' }}
            </span>
          </div>
        </el-form-item>

        <el-button type="primary" size="large" style="width: 100%" :loading="submitting" @click="submit">
          注册
        </el-button>
      </el-form>
      <div class="switch muted">
        已有账号？<router-link to="/login" class="link">去登录</router-link>
      </div>
      <div v-if="cfg?.ssoEnabled" class="sso-alt">
        <el-button link type="primary" @click="startSso">
          已有奶昔账号？使用 {{ cfg?.ssoName }} 一键登录
        </el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.auth {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 32px 16px;
  background: radial-gradient(1000px 500px at 50% -10%, #e8efff 0%, #f5f7fa 60%);
}

.card {
  width: 100%;
  max-width: 420px;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 16px;
  padding: 32px;
  box-shadow: var(--shadow-md);
}

h2 {
  font-size: 24px;
  margin: 0;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 18px;
  font-weight: 700;
  font-size: 15px;
}

.brand img {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  object-fit: cover;
}

.field-hint {
  font-size: 12px;
  line-height: 1.5;
  margin-top: 4px;
}

.sso-alt {
  margin-top: 8px;
  text-align: center;
}

.switch {
  margin-top: 18px;
  text-align: center;
  font-size: 13px;
}

.link {
  color: var(--primary);
  font-weight: 500;
}

.turnstile {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}

.turnstile-box {
  min-height: 65px;
}

.turnstile-hint {
  font-size: 12px;
}
</style>
