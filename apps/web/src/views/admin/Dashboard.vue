<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { Picture, User, FolderOpened, TrendCharts } from '@element-plus/icons-vue';
import RankBoard from '@/components/admin/RankBoard.vue';
import { api, formatBytes, type Stats } from '@/api';
import { useAuthStore } from '@/stores/auth';

const auth = useAuthStore();
const stats = ref<Stats | null>(null);
const loading = ref(false);

const cards = () => [
  { label: '用户总数', value: stats.value?.users ?? 0, icon: User, color: '#3b6ef5' },
  { label: '图片总数', value: stats.value?.images ?? 0, icon: Picture, color: '#17b26a' },
  { label: '占用空间', value: formatBytes(stats.value?.totalBytes), icon: FolderOpened, color: '#f79009' },
  { label: '累计访问', value: stats.value?.totalViews ?? 0, icon: TrendCharts, color: '#7a5af8' },
];

async function load() {
  loading.value = true;
  try {
    stats.value = await api.adminStats();
  } finally {
    loading.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div class="page" v-loading="loading">
    <div class="page-head">
      <div>
        <h1 class="page-title">管理概览</h1>
        <div class="page-sub">全站容量与访问情况</div>
      </div>
    </div>

    <div class="stat-grid">
      <div v-for="c in cards()" :key="c.label" class="card stat">
        <div class="stat-icon" :style="{ background: c.color + '14', color: c.color }">
          <el-icon :size="20"><component :is="c.icon" /></el-icon>
        </div>
        <div>
          <div class="stat-value">{{ c.value }}</div>
          <div class="stat-label muted">{{ c.label }}</div>
        </div>
      </div>
    </div>

    <div class="grid-2">
      <div class="card block">
        <h3>近 24 小时</h3>
        <div class="kv">
          <div class="kv-item">
            <div class="kv-value">{{ stats?.todayUploads ?? 0 }}</div>
            <div class="muted">新增图片</div>
          </div>
          <div class="kv-item">
            <div class="kv-value">{{ stats?.todayViews ?? 0 }}</div>
            <div class="muted">访问次数</div>
          </div>
        </div>
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="存储为本地磁盘"
          description="备份时同时备份数据库文件与 uploads 目录，两者缺一不可。"
          style="margin-top: 16px"
        />
      </div>

      <div class="card block">
        <h3>快捷入口</h3>
        <div class="links">
          <router-link to="/admin/users" class="link-card">
            <el-icon><User /></el-icon>
            <div>
              <div class="link-title">用户管理</div>
              <div class="muted">配额、禁用、API 权限</div>
            </div>
          </router-link>
          <router-link v-if="auth.isSuperAdmin" to="/admin/images" class="link-card">
            <el-icon><Picture /></el-icon>
            <div>
              <div class="link-title">全站图片</div>
              <div class="muted">查看与清理所有用户的图片</div>
            </div>
          </router-link>
        </div>
      </div>
    </div>

    <RankBoard style="margin-top: 18px" />
  </div>
</template>

<style scoped>
.stat-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 16px;
}

.stat {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 18px;
}

.stat-icon {
  width: 42px;
  height: 42px;
  border-radius: 11px;
  display: grid;
  place-items: center;
}

.stat-value {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.2;
}

.stat-label {
  font-size: 12px;
  margin-top: 2px;
}

.grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 18px;
  margin-top: 18px;
}

.block {
  padding: 18px 20px;
}

.block h3 {
  margin: 0 0 16px;
  font-size: 15px;
}

.kv {
  display: flex;
  gap: 40px;
}

.kv-value {
  font-size: 26px;
  font-weight: 700;
}

.kv-item .muted {
  font-size: 12px;
}

.links {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.link-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: 10px;
  transition: border-color 0.15s, background 0.15s;
  font-size: 13px;
}

.link-card:hover {
  border-color: var(--primary);
  background: #f7faff;
}

.link-title {
  font-weight: 600;
  margin-bottom: 2px;
}

@media (max-width: 900px) {
  .grid-2 {
    grid-template-columns: 1fr;
  }
}
</style>
