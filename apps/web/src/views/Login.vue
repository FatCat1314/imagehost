<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRouter, useRoute } from 'vue-router';
import { ElMessage } from 'element-plus';
import { api } from '@/api';
import { useAuthStore } from '@/stores/auth';

const LOGO = 'https://pic.fatcattech.cn/imgs/2025/09/18110401.png';

const router = useRouter();
const route = useRoute();
const auth = useAuthStore();
const formRef = ref();
const submitting = ref(false);
const ssoBusy = ref(false);
const ssoEnabled = ref(false);
const ssoName = ref('奶昔 SSO');

const form = reactive({ account: '', password: '' });
const loginError = ref('');
const rules = {
  account: [{ required: true, message: '请输入用户名或邮箱', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
};

function nextTarget() {
  return (route.query.redirect as string) || '/gallery';
}

async function submit() {
  await formRef.value?.validate();
  loginError.value = '';
  submitting.value = true;
  try {
    await auth.login(form.account.trim(), form.password);
    ElMessage.success('登录成功');
    router.replace(nextTarget());
  } catch (err: any) {
    if (err?.response?.status === 401) {
      loginError.value = '账号不存在或密码错误';
      ElMessage.error(loginError.value);
    } else if (!err?.response) {
      loginError.value = '网络异常，请稍后重试';
      ElMessage.error(loginError.value);
    }
    // 其他状态码已由 axios 拦截器弹出后端 message
  } finally {
    submitting.value = false;
  }
}

function startSso() {
  ssoBusy.value = true;
  window.location.href = api.ssoAuthorizeUrl();
}

onMounted(async () => {
  try {
    const cfg = await api.publicConfig();
    ssoEnabled.value = cfg.ssoEnabled;
    if (cfg.ssoName) ssoName.value = cfg.ssoName;
  } catch {
    ssoEnabled.value = false;
  }

  const error = route.query.sso_error as string | undefined;
  const code = route.query.sso_code as string | undefined;

  if (error) {
    ElMessage.error(error);
    router.replace({ path: '/login' });
    return;
  }
  if (code) {
    ssoBusy.value = true;
    try {
      await auth.loginWithSso(code);
      ElMessage.success(`${ssoName.value} 登录成功`);
      router.replace(nextTarget());
    } catch {
      router.replace({ path: '/login' });
    } finally {
      ssoBusy.value = false;
    }
  }
});
</script>

<template>
  <div class="auth">
    <section class="hero">
      <div class="hero-inner">
        <img class="logo" :src="LOGO" alt="肥喵公益图床" />
        <h1>肥喵公益图床</h1>
        <p>公益运营 · 永久免费 · 直链分享 · API 上传</p>
        <ul>
          <li>支持奶昔 SSO 一键登录，无需重复注册</li>
          <li>每张图片自动压缩并生成 WebP 缩略图</li>
          <li>秒传去重，重复文件不占双倍空间</li>
          <li>多用户数据隔离，直链稳定可外链</li>
        </ul>
      </div>
    </section>

    <section class="panel">
      <div class="form-wrap">
        <h2>登录</h2>
        <p class="muted" style="margin: 6px 0 24px">
          使用用户名 / 邮箱，或直接通过 {{ ssoName }} 登录
        </p>

        <el-button v-if="ssoEnabled" class="sso-btn" size="large" :loading="ssoBusy" @click="startSso">
          <span class="sso-dot"></span>
          使用 {{ ssoName }} 登录
        </el-button>

        <div v-if="ssoEnabled" class="divider"><span>或使用账号密码</span></div>

        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
          <el-form-item label="账号" prop="account">
            <el-input
              v-model="form.account"
              placeholder="用户名 / 邮箱"
              size="large"
              autocomplete="username"
              @input="loginError = ''"
            />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              show-password
              placeholder="密码"
              size="large"
              autocomplete="current-password"
              @keyup.enter="submit"
              @input="loginError = ''"
            />
          </el-form-item>
          <div v-if="loginError" class="login-error" role="alert">{{ loginError }}</div>
          <el-button type="primary" size="large" style="width: 100%" :loading="submitting" @click="submit">
            登录
          </el-button>
        </el-form>

        <div class="switch muted">
          <router-link to="/forgot-password" class="link">忘记密码？</router-link>
          <span>还没有账号？<router-link to="/register" class="link">立即注册</router-link></span>
        </div>
        <p class="hint muted">
          注册仅支持 QQ / 163 / 126 邮箱；使用 {{ ssoName }} 登录可直接复用奶昔账号邮箱。
        </p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.auth {
  min-height: 100vh;
  display: grid;
  grid-template-columns: 1.1fr 1fr;
}

.hero {
  background: linear-gradient(150deg, #1d3a8a 0%, #3b6ef5 55%, #6f9dff 100%);
  color: #fff;
  display: flex;
  align-items: center;
  padding: 56px;
}

.hero-inner {
  max-width: 430px;
}

.logo {
  width: 64px;
  height: 64px;
  border-radius: 16px;
  background: #fff;
  object-fit: cover;
  margin-bottom: 24px;
  box-shadow: 0 10px 24px rgba(8, 20, 60, 0.28);
}

.hero h1 {
  font-size: 34px;
  margin: 0 0 12px;
}

.hero p {
  opacity: 0.85;
  line-height: 1.7;
  margin: 0 0 28px;
}

.hero ul {
  padding-left: 18px;
  opacity: 0.8;
  line-height: 2;
  font-size: 14px;
}

.panel {
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;
  padding: 32px;
}

.form-wrap {
  width: 100%;
  max-width: 360px;
}

.form-wrap h2 {
  font-size: 26px;
  margin: 0;
}

.login-error {
  margin: -4px 0 14px;
  padding: 9px 12px;
  border-radius: 8px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #dc2626;
  font-size: 13px;
  line-height: 1.4;
}

.sso-btn {
  width: 100%;
  height: 44px;
  font-weight: 600;
  border: 1px solid #ffd8c2;
  background: #fff7f2;
  color: #c2410c;
}

.sso-btn:hover {
  border-color: #ffb98f;
  background: #ffefe4;
  color: #b03a0b;
}

.sso-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #f97316;
  margin-right: 8px;
}

.divider {
  display: flex;
  align-items: center;
  gap: 10px;
  color: var(--text-muted);
  font-size: 12px;
  margin: 18px 0;
}

.divider::before,
.divider::after {
  content: '';
  flex: 1;
  height: 1px;
  background: var(--border);
}

.switch {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 20px;
  text-align: center;
  font-size: 13px;
}

.hint {
  margin-top: 10px;
  font-size: 12px;
  line-height: 1.6;
  text-align: center;
}

.link {
  color: var(--primary);
  font-weight: 500;
}

@media (max-width: 860px) {
  .auth {
    grid-template-columns: 1fr;
  }

  .hero {
    display: none;
  }
}
</style>
