<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, CopyDocument, Key } from '@element-plus/icons-vue';
import { api, type ApiToken, formatDate } from '@/api';
import { useAuthStore } from '@/stores/auth';
import { copyText } from '@/utils';

const auth = useAuthStore();
const tokens = ref<ApiToken[]>([]);
const loading = ref(false);
const dialog = ref(false);
const creating = ref(false);
const created = ref<{ name: string; token: string } | null>(null);
const form = reactive({ name: '', expiresDays: 0 });

const enabled = computed(() => auth.user?.apiEnabled);

const curl = computed(
  () => `curl -X POST ${location.origin}/api/upload \\
  -H "X-API-Token: <你的 Token>" \\
  -F "file=@./photo.png"`,
);

const script = computed(
  () => `# 上传并取出直链
resp=$(curl -s -X POST ${location.origin}/api/upload \\
  -H "X-API-Token: <你的 Token>" \\
  -F "file=@./photo.png")
echo "$resp" | python3 -c 'import sys,json;print(json.load(sys.stdin)["url"])'`,
);

async function load() {
  if (!enabled.value) return;
  loading.value = true;
  try {
    tokens.value = await api.tokens();
  } finally {
    loading.value = false;
  }
}

function openCreate() {
  form.name = '';
  form.expiresDays = 0;
  dialog.value = true;
}

async function create() {
  if (!form.name.trim()) return ElMessage.warning('请输入用途名称');
  creating.value = true;
  try {
    const res = await api.createToken({
      name: form.name.trim(),
      expiresDays: form.expiresDays > 0 ? form.expiresDays : undefined,
    });
    created.value = { name: res.name, token: res.token };
    dialog.value = false;
    await load();
  } finally {
    creating.value = false;
  }
}

async function remove(token: ApiToken) {
  await ElMessageBox.confirm(`删除 Token「${token.name}」后，使用它的客户端将立即失效。`, '删除 Token', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  });
  await api.deleteToken(token.id);
  ElMessage.success('已删除');
  await load();
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">API 上传</h1>
        <div class="page-sub">通过 Token 调用上传接口，可接入 PicGo、Typora、脚本</div>
      </div>
      <el-button v-if="enabled" type="primary" :icon="Plus" @click="openCreate">新建 Token</el-button>
    </div>

    <el-alert
      v-if="!enabled"
      type="warning"
      show-icon
      :closable="false"
      title="API 上传权限未开通"
      description="请联系管理员在「用户管理」中为你的账号开启 API 上传权限。"
      style="margin-bottom: 16px"
    />

    <template v-if="enabled">
      <div v-loading="loading" class="card list">
        <div v-if="tokens.length === 0" class="empty">
          <el-icon :size="30" color="#b6c0d4"><Key /></el-icon>
          <div style="margin-top: 8px">还没有 Token</div>
        </div>
        <div v-for="token in tokens" :key="token.id" class="token-row">
          <div class="token-main">
            <div class="token-name">
              {{ token.name }}
              <el-tag size="small" type="info" effect="plain" class="mono">{{ token.prefix }}…</el-tag>
            </div>
            <div class="token-meta muted">
              创建于 {{ formatDate(token.createdAt) }}
              · 最近使用 {{ token.lastUsedAt ? formatDate(token.lastUsedAt) : '从未' }}
              · {{ token.expiresAt ? `有效期至 ${formatDate(token.expiresAt)}` : '长期有效' }}
            </div>
          </div>
          <el-button text type="danger" size="small" @click="remove(token)">删除</el-button>
        </div>
      </div>

      <div class="card docs">
        <h3>如何使用</h3>
        <p class="muted">
          请求头带上 <code>X-API-Token</code>，以 multipart/form-data 上传字段名为 <code>file</code>。
          响应 JSON 中 <code>url / markdown / html / bbcode</code> 可直接使用。
        </p>
        <div class="code-block">
          <pre>{{ curl }}</pre>
          <el-button size="small" text :icon="CopyDocument" @click="copyText(curl)">复制</el-button>
        </div>
        <div class="code-block">
          <pre>{{ script }}</pre>
          <el-button size="small" text :icon="CopyDocument" @click="copyText(script)">复制</el-button>
        </div>
        <p class="muted" style="margin-top: 12px">
          参数：<code>albumId</code> 可选，指定相册；<code>publicVisible=0/1</code> 控制是否生成公开直链。
        </p>
      </div>
    </template>

    <el-dialog v-model="dialog" title="新建 Token" width="420px">
      <el-form label-position="top">
        <el-form-item label="用途名称" required>
          <el-input v-model="form.name" placeholder="例如：PicGo / 笔记本" maxlength="80" />
        </el-form-item>
        <el-form-item label="有效期">
          <el-select v-model="form.expiresDays" style="width: 100%">
            <el-option label="长期有效" :value="0" />
            <el-option label="30 天" :value="30" />
            <el-option label="90 天" :value="90" />
            <el-option label="365 天" :value="365" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="create">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog
      :model-value="Boolean(created)"
      title="Token 已创建"
      width="520px"
      :close-on-click-modal="false"
      @update:model-value="created = null"
    >
      <el-alert type="warning" :closable="false" show-icon title="请立即保存，关闭后无法再次查看完整 Token" />
      <div class="created-token mono">{{ created?.token }}</div>
      <template #footer>
        <el-button type="primary" :icon="CopyDocument" @click="copyText(created?.token || '')">复制 Token</el-button>
        <el-button @click="created = null">我已保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.list {
  padding: 4px 16px;
}

.token-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 0;
  border-bottom: 1px solid #f1f3f7;
  gap: 12px;
}

.token-row:last-child {
  border-bottom: none;
}

.token-name {
  font-size: 14px;
  font-weight: 500;
  display: flex;
  align-items: center;
  gap: 8px;
}

.token-meta {
  font-size: 12px;
  margin-top: 4px;
}

.docs {
  margin-top: 18px;
  padding: 18px 20px;
}

.docs h3 {
  margin: 0 0 8px;
  font-size: 15px;
}

.docs p {
  font-size: 13px;
  line-height: 1.7;
  margin: 0 0 10px;
}

code {
  background: #f2f5fa;
  padding: 1px 5px;
  border-radius: 4px;
  font-size: 12px;
}

.code-block {
  position: relative;
  background: #0f172a;
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 10px;
}

.code-block pre {
  margin: 0;
  color: #d7e2f5;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-all;
  padding-right: 60px;
}

.code-block :deep(.el-button) {
  position: absolute;
  top: 8px;
  right: 8px;
  color: #9db3d6;
}

.created-token {
  margin-top: 14px;
  padding: 12px;
  background: #f5f8ff;
  border: 1px dashed #b9caf0;
  border-radius: 8px;
  word-break: break-all;
  font-size: 13px;
}
</style>
