<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { api, formatBytes, formatDate, type CopyFormat } from '@/api';
import { useAuthStore } from '@/stores/auth';
import { COPY_FORMAT_OPTIONS } from '@/utils';

const auth = useAuthStore();
const profileRef = ref();
const pwdRef = ref();
const savingProfile = ref(false);
const savingPwd = ref(false);
const savingFormat = ref(false);

const profile = reactive({ nickname: '', email: '' });
const pwd = reactive({ oldPassword: '', newPassword: '', confirm: '' });
const copyFormat = ref<CopyFormat>('url');

const currentFormatHint = computed(
  () => COPY_FORMAT_OPTIONS.find((o) => o.value === copyFormat.value)?.hint ?? '',
);

const profileRules = {
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
};
const pwdRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 64, message: '长度 6-64 位', trigger: 'blur' },
  ],
  confirm: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_r: unknown, v: string, cb: (e?: Error) => void) =>
        v === pwd.newPassword ? cb() : cb(new Error('两次输入不一致')),
      trigger: 'blur',
    },
  ],
};

const usagePercent = ref(0);

function syncUser() {
  const u = auth.user;
  if (!u) return;
  profile.nickname = u.nickname || '';
  profile.email = u.email;
  copyFormat.value = (u.copyFormat as CopyFormat) || 'url';
  usagePercent.value = u.quotaBytes ? Math.min(100, Math.round((u.usedBytes / u.quotaBytes) * 100)) : 0;
}

/** Persists the preference right away so every copy button follows it immediately. */
async function changeCopyFormat(value: CopyFormat) {
  const previous = (auth.user?.copyFormat as CopyFormat) || 'url';
  savingFormat.value = true;
  try {
    const updated = await api.updateProfile({ copyFormat: value });
    if (auth.user) auth.user = updated;
    const label = COPY_FORMAT_OPTIONS.find((o) => o.value === value)?.label ?? value;
    ElMessage.success(`默认复制格式已设为「${label}」`);
  } catch {
    copyFormat.value = previous;
  } finally {
    savingFormat.value = false;
  }
}

async function saveProfile() {
  await profileRef.value?.validate();
  savingProfile.value = true;
  try {
    await api.updateProfile({ nickname: profile.nickname.trim(), email: profile.email.trim() });
    await auth.fetchMe();
    syncUser();
    ElMessage.success('资料已更新');
  } finally {
    savingProfile.value = false;
  }
}

async function savePwd() {
  await pwdRef.value?.validate();
  savingPwd.value = true;
  try {
    await api.changePassword(pwd.oldPassword, pwd.newPassword);
    ElMessage.success('密码已更新');
    pwd.oldPassword = '';
    pwd.newPassword = '';
    pwd.confirm = '';
  } finally {
    savingPwd.value = false;
  }
}

onMounted(async () => {
  if (!auth.user) await auth.fetchMe().catch(() => null);
  syncUser();
});
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">账号设置</h1>
        <div class="page-sub">管理个人资料与登录密码</div>
      </div>
    </div>

    <div class="layout">
      <div class="col">
        <div class="card block">
          <h3>个人资料</h3>
          <el-form ref="profileRef" :model="profile" :rules="profileRules" label-position="top">
            <el-form-item label="用户名">
              <el-input :model-value="auth.user?.username" disabled />
            </el-form-item>
            <el-form-item label="昵称">
              <el-input v-model="profile.nickname" maxlength="60" />
            </el-form-item>
            <el-form-item label="邮箱" prop="email">
              <el-input v-model="profile.email" />
            </el-form-item>
            <el-button type="primary" :loading="savingProfile" @click="saveProfile">保存资料</el-button>
          </el-form>
        </div>

        <div class="card block">
          <h3>修改密码</h3>
          <el-form ref="pwdRef" :model="pwd" :rules="pwdRules" label-position="top">
            <el-form-item label="原密码" prop="oldPassword">
              <el-input v-model="pwd.oldPassword" type="password" show-password />
            </el-form-item>
            <el-form-item label="新密码" prop="newPassword">
              <el-input v-model="pwd.newPassword" type="password" show-password />
            </el-form-item>
            <el-form-item label="确认新密码" prop="confirm">
              <el-input v-model="pwd.confirm" type="password" show-password />
            </el-form-item>
            <el-button type="primary" :loading="savingPwd" @click="savePwd">更新密码</el-button>
          </el-form>
        </div>
      </div>

      <div class="col">
        <div class="card block">
          <h3>默认复制格式</h3>
          <div class="hint muted">上传完成后点复制、或图库卡片上的复制按钮，都会按这里选定的格式生成链接。</div>
          <el-radio-group
            v-model="copyFormat"
            class="format-group"
            :disabled="savingFormat"
            @change="changeCopyFormat"
          >
            <el-radio-button v-for="o in COPY_FORMAT_OPTIONS" :key="o.value" :value="o.value">
              {{ o.label }}
            </el-radio-button>
          </el-radio-group>
          <div class="format-preview">
            <span class="muted">复制效果</span>
            <code>{{ currentFormatHint }}</code>
          </div>
        </div>

        <div class="card block">
          <h3>存储配额</h3>
          <el-progress :percentage="usagePercent" :stroke-width="10" :status="usagePercent > 90 ? 'exception' : ''" />
          <div class="quota-line">
            <span class="muted">已使用 {{ formatBytes(auth.user?.usedBytes) }}</span>
            <span class="muted">上限 {{ formatBytes(auth.user?.quotaBytes) }}</span>
          </div>
          <div class="info-row">
            <span class="muted">账号角色</span>
            <el-tag size="small" :type="auth.isSuperAdmin ? 'danger' : auth.isAdmin ? 'warning' : 'info'">
              {{ auth.isSuperAdmin ? '超级管理员' : auth.isAdmin ? '管理员' : '普通用户' }}
            </el-tag>
          </div>
          <div class="info-row">
            <span class="muted">API 上传</span>
            <el-tag size="small" :type="auth.user?.apiEnabled ? 'success' : 'info'">
              {{ auth.user?.apiEnabled ? '已开通' : '未开通' }}
            </el-tag>
          </div>
          <div class="info-row">
            <span class="muted">注册时间</span>
            <span class="muted">{{ formatDate(auth.user?.createdAt) }}</span>
          </div>
        </div>

        <div class="card block tips">
          <h3>使用提示</h3>
          <ul>
            <li>私有图片不会生成公开直链，只有登录后的本人可以查看。</li>
            <li>重复上传同一张图片会命中秒传，不重复占用空间。</li>
            <li>删除图片会同时删除磁盘文件，链接立即失效。</li>
            <li>需要第三方客户端上传时，在「API 上传」页创建 Token。</li>
          </ul>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.layout {
  display: grid;
  grid-template-columns: 1.35fr 1fr;
  gap: 18px;
  align-items: start;
}

.col {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.block {
  padding: 20px;
}

.block h3 {
  margin: 0 0 16px;
  font-size: 15px;
}

.quota-line {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  margin: 8px 0 16px;
}

.info-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 0;
  border-top: 1px solid #f1f3f7;
  font-size: 13px;
}

.hint {
  font-size: 12px;
  line-height: 1.7;
  margin-bottom: 12px;
}

.format-group {
  width: 100%;
  flex-wrap: wrap;
}

.format-group :deep(.el-radio-button) {
  margin-bottom: 0;
}

.format-group :deep(.el-radio-button__inner) {
  border-radius: 0;
}

.format-preview {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
  font-size: 12px;
  flex-wrap: wrap;
}

.format-preview code {
  background: #f4f6fa;
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 4px 8px;
  color: #33415c;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  word-break: break-all;
}

.tips ul {
  margin: 0;
  padding-left: 18px;
  color: var(--text-muted);
  font-size: 13px;
  line-height: 2;
}

@media (max-width: 1000px) {
  .layout {
    grid-template-columns: 1fr;
  }
}
</style>
