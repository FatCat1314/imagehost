<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Search } from '@element-plus/icons-vue';
import { api, formatBytes, formatDate, type User } from '@/api';
import { useAuthStore } from '@/stores/auth';

const auth = useAuthStore();
const rows = ref<User[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(20);
const keyword = ref('');
const loading = ref(false);

const dialog = ref(false);
const saving = ref(false);
const deleting = ref(false);
const editing = ref<User | null>(null);
const form = reactive({ nickname: '', role: 'USER', quotaMb: 1024, enabled: true, apiEnabled: false });

async function load() {
  loading.value = true;
  try {
    const res = await api.adminUsers({ page: page.value, size: size.value, keyword: keyword.value.trim() || undefined });
    rows.value = res.items;
    total.value = res.total;
  } finally {
    loading.value = false;
  }
}

function openEdit(user: User) {
  editing.value = user;
  form.nickname = user.nickname || '';
  form.role = user.role;
  form.quotaMb = Math.round(user.quotaBytes / 1024 / 1024);
  form.enabled = user.enabled;
  form.apiEnabled = user.apiEnabled;
  dialog.value = true;
}

async function save() {
  if (!editing.value) return;
  saving.value = true;
  try {
    await api.adminUpdateUser(editing.value.id, {
      nickname: form.nickname.trim() || undefined,
      ...(auth.isSuperAdmin ? { role: form.role as 'USER' | 'ADMIN' | 'SUPER_ADMIN' } : {}),
      quotaBytes: form.quotaMb * 1024 * 1024,
      enabled: form.enabled,
      apiEnabled: form.apiEnabled,
    });
    ElMessage.success('已保存');
    dialog.value = false;
    await load();
    if (editing.value.id === auth.user?.id) await auth.fetchMe();
  } finally {
    saving.value = false;
  }
}

function quotaPercent(user: User) {
  if (!user.quotaBytes) return 0;
  return Math.min(100, Math.round((user.usedBytes / user.quotaBytes) * 100));
}

function resetPage() {
  page.value = 1;
  load();
}

async function removeUser() {
  if (!editing.value) return;
  const u = editing.value;
  // 账号会真正删除，图片刻意保留；二次确认避免误操作
  try {
    await ElMessageBox.confirm(
      `确定删除用户「${u.nickname || u.username}」吗？\n\n该操作不可恢复，但其上传的图片会被保留，仍可正常访问。`,
      '删除用户',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' },
    );
  } catch {
    return; // 用户取消
  }
  deleting.value = true;
  try {
    const res = await api.adminDeleteUser(u.id);
    ElMessage.success(res.message || `已删除用户 ${res.username}，保留 ${res.imagesKept} 张图片`);
    dialog.value = false;
    await load();
  } finally {
    deleting.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">用户管理</h1>
        <div class="page-sub">共 {{ total }} 个用户 · 数据互相隔离</div>
      </div>
      <div style="display: flex; gap: 8px">
        <el-input
          v-model="keyword"
          placeholder="搜索用户名或邮箱"
          :prefix-icon="Search"
          clearable
          style="width: 220px"
          @keyup.enter="resetPage"
          @clear="resetPage"
        />
        <el-button @click="resetPage">搜索</el-button>
      </div>
    </div>

    <div class="card table-card" v-loading="loading">
      <el-table :data="rows" size="default" empty-text="没有匹配的用户">
        <el-table-column label="用户" min-width="180">
          <template #default="{ row }">
            <div class="user-cell">
              <el-avatar :size="30" style="background: var(--primary)">
                {{ (row.nickname || row.username).slice(0, 1).toUpperCase() }}
              </el-avatar>
              <div>
                <div class="name">
                  {{ row.nickname || row.username }}
                  <el-tag v-if="row.role === 'SUPER_ADMIN'" size="small" type="danger" effect="light">超级管理员</el-tag>
                  <el-tag v-else-if="row.role === 'ADMIN'" size="small" type="warning" effect="light">管理员</el-tag>
                  <el-tag v-if="!row.enabled" size="small" type="danger" effect="light">已禁用</el-tag>
                </div>
                <div class="muted mono">{{ row.username }} · {{ row.email }}</div>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="存储用量" width="200">
          <template #default="{ row }">
            <div class="quota-cell">
              <el-progress :percentage="quotaPercent(row)" :stroke-width="5" :show-text="false"
                :status="quotaPercent(row) > 90 ? 'exception' : ''" />
              <div class="muted" style="font-size: 11px">
                {{ formatBytes(row.usedBytes) }} / {{ formatBytes(row.quotaBytes) }}
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="API 上传" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.apiEnabled ? 'success' : 'info'" effect="plain">
              {{ row.apiEnabled ? '已开通' : '未开通' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="注册时间" width="170">
          <template #default="{ row }">
            <span class="muted">{{ formatDate(row.createdAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="90" align="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="openEdit(row)">编辑</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="page"
          :page-size="size"
          :total="total"
          layout="prev, pager, next"
          background
          @current-change="load"
        />
      </div>
    </div>

    <el-dialog v-model="dialog" title="编辑用户" width="460px">
      <el-form v-if="editing" label-position="top">
        <el-form-item label="昵称">
          <el-input v-model="form.nickname" maxlength="60" />
        </el-form-item>
        <el-form-item v-if="auth.isSuperAdmin" label="角色">
          <el-select v-model="form.role" style="width: 100%" :disabled="editing.id === auth.user?.id">
            <el-option label="普通用户" value="USER" />
            <el-option label="管理员" value="ADMIN" />
            <el-option label="超级管理员" value="SUPER_ADMIN" />
          </el-select>
        </el-form-item>
        <el-form-item label="存储配额（MB）">
          <el-input-number v-model="form.quotaMb" :min="1" :max="1048576" :step="512" style="width: 100%" />
          <div class="muted" style="font-size: 12px; margin-top: 4px">
            已使用 {{ formatBytes(editing.usedBytes) }}
          </div>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.enabled" active-text="启用" inactive-text="禁用"
            :disabled="editing.id === auth.user?.id" />
        </el-form-item>
        <el-form-item label="API 上传权限">
          <el-switch v-model="form.apiEnabled" active-text="允许创建 Token 并调用上传接口" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dlg-footer">
          <el-button
            v-if="auth.isSuperAdmin"
            type="danger"
            plain
            :loading="deleting"
            :disabled="!editing || editing.id === auth.user?.id"
            @click="removeUser"
          >
            删除用户
          </el-button>
          <span class="spacer" />
          <el-button @click="dialog = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.table-card {
  padding: 6px 16px 16px;
}

.user-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.name {
  font-size: 13px;
  font-weight: 500;
  display: flex;
  align-items: center;
  gap: 6px;
}

.quota-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding-top: 14px;
}

.dlg-footer {
  display: flex;
  align-items: center;
  gap: 8px;
}

.dlg-footer .spacer {
  flex: 1;
}
</style>
