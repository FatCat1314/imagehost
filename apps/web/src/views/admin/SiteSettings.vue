<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { api } from '@/api';
import type { SsoSettings, SsoTestResult, TurnstileSettings } from '@/api';

const loading = ref(true);
const savingSso = ref(false);
const savingTurnstile = ref(false);
const testing = ref(false);

const sso = reactive({
  enabled: false,
  name: 'SSO 登录',
  issuer: '',
  clientId: '',
  scopes: 'openid profile email',
  authorizeEndpoint: '',
  tokenEndpoint: '',
  userinfoEndpoint: '',
  hasClientSecret: false,
  redirectUri: '',
  ready: false,
});
const ssoSecret = ref('');
const clearSsoSecret = ref(false);

const ts = reactive({
  enabled: false,
  siteKey: '',
  hasSecretKey: false,
  ready: false,
});
const tsSecret = ref('');
const clearTsSecret = ref(false);

const testResult = ref<SsoTestResult | null>(null);

async function load() {
  loading.value = true;
  try {
    const [s, t]: [SsoSettings, TurnstileSettings] = await Promise.all([
      api.adminGetSsoSettings(),
      api.adminGetTurnstileSettings(),
    ]);
    Object.assign(sso, s);
    Object.assign(ts, t);
    ssoSecret.value = '';
    clearSsoSecret.value = false;
    tsSecret.value = '';
    clearTsSecret.value = false;
  } catch (e: any) {
    ElMessage.error(e?.message || '加载设置失败');
  } finally {
    loading.value = false;
  }
}

async function saveSso() {
  if (sso.enabled && (!sso.issuer.trim() || !sso.clientId.trim())) {
    ElMessage.warning('启用 SSO 前请先填写 Issuer 与 Client ID');
    return;
  }
  savingSso.value = true;
  try {
    const payload: Record<string, unknown> = {
      enabled: sso.enabled,
      name: sso.name,
      issuer: sso.issuer.trim(),
      clientId: sso.clientId.trim(),
      scopes: sso.scopes,
      authorizeEndpoint: sso.authorizeEndpoint,
      tokenEndpoint: sso.tokenEndpoint,
      userinfoEndpoint: sso.userinfoEndpoint,
    };
    if (clearSsoSecret.value) payload.clearClientSecret = true;
    else if (ssoSecret.value.trim()) payload.clientSecret = ssoSecret.value.trim();
    const updated = await api.adminUpdateSsoSettings(payload);
    Object.assign(sso, updated);
    ssoSecret.value = '';
    clearSsoSecret.value = false;
    ElMessage.success('SSO 设置已保存，立即生效');
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败');
  } finally {
    savingSso.value = false;
  }
}

async function testSso() {
  if (!sso.issuer.trim()) {
    ElMessage.warning('请先填写 Issuer');
    return;
  }
  testing.value = true;
  testResult.value = null;
  try {
    testResult.value = await api.adminTestSso(sso.issuer.trim());
  } catch (e: any) {
    ElMessage.error(e?.message || '测试失败');
  } finally {
    testing.value = false;
  }
}

async function saveTurnstile() {
  savingTurnstile.value = true;
  try {
    const payload: Record<string, unknown> = {
      enabled: ts.enabled,
      siteKey: ts.siteKey.trim(),
    };
    if (clearTsSecret.value) payload.clearSecretKey = true;
    else if (tsSecret.value.trim()) payload.secretKey = tsSecret.value.trim();
    const updated = await api.adminUpdateTurnstileSettings(payload);
    Object.assign(ts, updated);
    tsSecret.value = '';
    clearTsSecret.value = false;
    ElMessage.success('Turnstile 设置已保存，立即生效');
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败');
  } finally {
    savingTurnstile.value = false;
  }
}

function clearSsoConfirm() {
  ElMessageBox.confirm('确定清除已保存的 Client Secret 吗？清除后 SSO 会立即不可用。', '确认清除', { type: 'warning' })
    .then(() => (clearSsoSecret.value = true))
    .catch(() => null);
}

function clearTsConfirm() {
  ElMessageBox.confirm('确定清除已保存的 Secret Key 吗？清除后人机验证会立即停用。', '确认清除', { type: 'warning' })
    .then(() => (clearTsSecret.value = true))
    .catch(() => null);
}

onMounted(load);
</script>

<template>
  <div class="page site-settings" v-loading="loading">
    <div class="page-intro">第三方登录与人机验证，保存后立即生效，无需重启</div>

    <div class="card site-card">
      <div class="row-between">
        <h3>第三方登录（SSO / OIDC）</h3>
        <el-switch v-model="sso.enabled" active-text="启用" />
      </div>
      <div class="hint muted">
        支持任何标准 OIDC 服务商（奶昔、Zitadel、Auth0、Keycloak 等）。服务商侧创建应用时，
        回调地址填右侧所示值；保存后登录页自动出现 SSO 按钮。
      </div>
      <el-form label-position="top">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="Issuer（发现地址）">
              <el-input v-model="sso.issuer" placeholder="如 https://forum.naixi.net/link" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="显示名称（登录按钮文案）">
              <el-input v-model="sso.name" placeholder="如 奶昔 SSO" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="Client ID">
              <el-input v-model="sso.clientId" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="sso.hasClientSecret ? 'Client Secret（已设置，留空不修改）' : 'Client Secret'">
              <el-input v-model="ssoSecret" type="password" show-password :disabled="clearSsoSecret" placeholder="留空表示不修改" />
            </el-form-item>
            <div v-if="sso.hasClientSecret" class="hint muted">
              <el-checkbox v-model="clearSsoSecret" size="small">清除已保存的 Secret（保存后生效）</el-checkbox>
            </div>
          </el-col>
        </el-row>
        <el-form-item label="Scopes">
          <el-input v-model="sso.scopes" placeholder="openid profile email" />
        </el-form-item>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="回调地址（在服务商侧填写，只读）">
              <el-input :model-value="sso.redirectUri" readonly />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <el-tag :type="sso.ready ? 'success' : 'info'">{{ sso.ready ? '已就绪，登录页已显示按钮' : '未就绪（缺 Client ID / Secret 或未启用）' }}</el-tag>
            </el-form-item>
          </el-col>
        </el-row>
        <div class="advanced-box">
          <el-collapse>
            <el-collapse-item title="高级：手工指定端点（服务商发现文档不可用时才需要）">
              <el-row :gutter="16">
                <el-col :span="8"><el-form-item label="授权端点"><el-input v-model="sso.authorizeEndpoint" placeholder="留空自动发现" /></el-form-item></el-col>
                <el-col :span="8"><el-form-item label="Token 端点"><el-input v-model="sso.tokenEndpoint" placeholder="留空自动发现" /></el-form-item></el-col>
                <el-col :span="8"><el-form-item label="UserInfo 端点"><el-input v-model="sso.userinfoEndpoint" placeholder="留空自动发现" /></el-form-item></el-col>
              </el-row>
            </el-collapse-item>
          </el-collapse>
        </div>
        <div class="form-footer actions">
          <el-button type="primary" :loading="savingSso" @click="saveSso">保存 SSO 设置</el-button>
          <el-button :loading="testing" @click="testSso">测试 Issuer 连通性</el-button>
        </div>
      </el-form>
      <el-alert
        v-if="testResult"
        :type="testResult.ok ? 'success' : 'error'"
        :closable="true"
        :title="testResult.message"
        show-icon
        class="test-result"
      >
        <div v-if="testResult.ok" class="muted">
          授权：{{ testResult.authorizationEndpoint || '未返回' }}<br />
          Token：{{ testResult.tokenEndpoint || '未返回' }}
        </div>
      </el-alert>
    </div>

    <div class="card site-card">
      <div class="row-between">
        <h3>Cloudflare Turnstile 人机验证</h3>
        <el-switch v-model="ts.enabled" active-text="启用" />
      </div>
      <div class="hint muted">
        在 Cloudflare Dashboard → Turnstile 中创建站点获取 Site Key / Secret Key。
        启用后注册、登录、发码等表单会显示人机验证。
      </div>
      <el-form label-position="top">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="Site Key（可公开）">
              <el-input v-model="ts.siteKey" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="ts.hasSecretKey ? 'Secret Key（已设置，留空不修改）' : 'Secret Key'">
              <el-input v-model="tsSecret" type="password" show-password :disabled="clearTsSecret" placeholder="留空表示不修改" />
            </el-form-item>
            <div v-if="ts.hasSecretKey" class="hint muted">
              <el-checkbox v-model="clearTsSecret" size="small">清除已保存的 Secret Key（保存后生效）</el-checkbox>
            </div>
          </el-col>
        </el-row>
        <div class="form-footer row-between">
          <el-tag :type="ts.ready ? 'success' : 'info'">{{ ts.ready ? '已就绪' : '未就绪（缺 Secret Key 或未启用）' }}</el-tag>
          <el-button type="primary" :loading="savingTurnstile" @click="saveTurnstile">保存 Turnstile 设置</el-button>
        </div>
      </el-form>
    </div>
  </div>
</template>

<style scoped>
.site-settings {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.page-intro {
  font-size: 13px;
  color: var(--text-muted);
  margin-top: -4px;
}

.site-card {
  padding: 22px 24px 24px;
}

.row-between {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.row-between h3 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}
.hint {
  margin: 8px 0 20px;
  line-height: 1.6;
  font-size: 13px;
}
.form-footer {
  margin-top: 20px;
  padding-top: 18px;
  border-top: 1px solid var(--border);
}
.actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
.advanced-box {
  margin-bottom: 18px;
  background: var(--bg);
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 0 14px;
}
.advanced-box :deep(.el-collapse) {
  border: none;
}
.advanced-box :deep(.el-collapse-item__header) {
  background: transparent;
  border-bottom: none;
  height: 44px;
  font-size: 13px;
  font-weight: 500;
}
.advanced-box :deep(.el-collapse-item__wrap) {
  background: transparent;
  border-bottom: none;
}
.advanced-box :deep(.el-collapse-item__content) {
  padding: 4px 0 16px;
}
.test-result {
  margin-top: 16px;
}
</style>
