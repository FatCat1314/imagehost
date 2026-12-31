<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { api, type PublicConfig } from '@/api';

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
const formRef = ref();
const submitting = ref(false);
const cfg = ref<PublicConfig | null>(null);
const sending = ref(false);
const countdown = ref(0);
let timer: number | undefined;

const turnstileEl = ref<HTMLElement | null>(null);
const widgetId = ref<string | null>(null);
const turnstileToken = ref('');

const form = reactive({ email: '', code: '', password: '', confirm: '' });

const rules = {
  email: [
    { required: true, message: '请输入注册邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' },
  ],
  code: [
    { required: true, message: '请输入邮箱验证码', trigger: 'blur' },
    { pattern: /^\d{6}$/, message: '请输入邮件中的 6 位验证码', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 64, message: '长度 6-64 位', trigger: 'blur' },
  ],
  confirm: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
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
    },
    'expired-callback': () => {
      turnstileToken.value = '';
    },
    'error-callback': () => {
      turnstileToken.value = '';
      ElMessage.warning('人机验证加载异常，请刷新页面重试');
    },
  });
}

function resetTurnstile() {
  turnstileToken.value = '';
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
    const res = await api.sendResetCode(form.email.trim(), turnstileToken.value || undefined);
    ElMessage.success(res.message || '如果该邮箱已注册，验证码已发送');
    startCountdown(res.resendSeconds || cfg.value?.codeResendSeconds || 60);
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
  submitting.value = true;
  try {
    await api.resetPassword({
      email: form.email.trim(),
      code: form.code.trim(),
      newPassword: form.password,
    });
    ElMessage.success('密码已重置，请使用新密码登录');
    router.replace('/login');
  } catch {
    /* handled by the axios interceptor */
  } finally {
    submitting.value = false;
  }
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
      <h2>找回密码</h2>
      <p class="muted" style="margin: 6px 0 22px">
        输入注册时使用的邮箱，通过邮件验证码重置密码
      </p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="注册邮箱" prop="email">
          <el-input v-model="form.email" placeholder="请输入注册邮箱" autocomplete="email" />
        </el-form-item>
        <el-form-item label="邮箱验证码" prop="code">
          <el-input v-model="form.code" placeholder="6 位数字验证码" maxlength="6">
            <template #append>
              <el-button :disabled="countdown > 0 || sending" :loading="sending" @click="sendCode">
                {{ countdown > 0 ? `${countdown} 秒后重发` : '发送验证码' }}
              </el-button>
            </template>
          </el-input>
        </el-form-item>
        <el-form-item label="新密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="至少 6 位" autocomplete="new-password" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirm">
          <el-input
            v-model="form.confirm"
            type="password"
            show-password
            placeholder="请再次输入新密码"
            autocomplete="new-password"
            @keyup.enter="submit"
          />
        </el-form-item>

        <el-form-item v-if="cfg?.turnstileEnabled">
          <div class="turnstile">
            <div ref="turnstileEl" class="turnstile-box"></div>
          </div>
        </el-form-item>

        <el-button type="primary" size="large" style="width: 100%" :loading="submitting" @click="submit">
          重置密码
        </el-button>
      </el-form>
      <div class="switch muted">
        想起来了？<router-link to="/login" class="link">返回登录</router-link>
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
  width: 100%;
}

.turnstile-box {
  min-height: 65px;
}
</style>
