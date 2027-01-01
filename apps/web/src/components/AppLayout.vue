<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Picture, UploadFilled, Folder, Key, Setting, DataLine, User, Files, SwitchButton } from '@element-plus/icons-vue';
import { useAuthStore } from '@/stores/auth';
import { formatBytes } from '@/api';

const route = useRoute();
const router = useRouter();
const auth = useAuthStore();

const LOGO = 'https://pic.fatcattech.cn/imgs/2025/09/18110401.png';

const menus = computed(() => {
  const base = [
    { path: '/gallery', label: '图库', icon: Picture },
    { path: '/upload', label: '上传', icon: UploadFilled },
    { path: '/albums', label: '相册', icon: Folder },
    { path: '/tokens', label: 'API 上传', icon: Key },
    { path: '/settings', label: '账号设置', icon: Setting },
  ];
  if (auth.isAdmin) {
    base.push(
      { path: '/admin', label: '管理概览', icon: DataLine },
      { path: '/admin/users', label: '用户管理', icon: User },
    );
    if (auth.isSuperAdmin) {
      base.push(
        { path: '/admin/settings', label: '站点设置', icon: Setting },
        { path: '/admin/images', label: '全站图片', icon: Files },
      );
    }
  }
  return base;
});

const usagePercent = computed(() => {
  const u = auth.user;
  if (!u || u.quotaBytes <= 0) return 0;
  return Math.min(100, Math.round((u.usedBytes / u.quotaBytes) * 100));
});

const SITE_LAUNCH = new Date('2026-11-03T00:00:00+08:00');
const uptimeText = ref('');
let uptimeTimer: ReturnType<typeof setInterval> | undefined;

function updateUptime() {
  const diff = Math.max(0, Date.now() - SITE_LAUNCH.getTime());
  const d = Math.floor(diff / 86400000);
  const h = Math.floor(diff / 3600000) % 24;
  const m = Math.floor(diff / 60000) % 60;
  const s = Math.floor(diff / 1000) % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  uptimeText.value = `${d}天${pad(h)}时${pad(m)}分${pad(s)}秒`;
}

onMounted(() => {
  updateUptime();
  uptimeTimer = setInterval(updateUptime, 1000);
});
onUnmounted(() => clearInterval(uptimeTimer));

function logout() {
  auth.logout();
  router.push('/login');
}
</script>

<template>
  <div class="shell">
    <aside class="sidebar">
      <div class="brand">
        <img class="brand-mark" :src="LOGO" alt="肥喵公益图床" />
        <div>
          <div class="brand-name">肥喵公益图床</div>
          <div class="brand-sub">FATCAT · IMG</div>
        </div>
      </div>

      <nav class="nav">
        <router-link
          v-for="m in menus"
          :key="m.path"
          :to="m.path"
          class="nav-item"
          :class="{ active: route.path === m.path || (m.path !== '/admin' && route.path.startsWith(m.path + '/')) }"
        >
          <el-icon :size="17"><component :is="m.icon" /></el-icon>
          <span>{{ m.label }}</span>
        </router-link>
      </nav>

      <div class="quota">
        <div class="quota-head">
          <span>存储空间</span>
          <span class="muted">{{ usagePercent }}%</span>
        </div>
        <el-progress :percentage="usagePercent" :show-text="false" :stroke-width="6" />
        <div class="quota-text muted">
          {{ formatBytes(auth.user?.usedBytes) }} / {{ formatBytes(auth.user?.quotaBytes) }}
        </div>
      </div>
    </aside>

    <div class="main">
      <header class="topbar">
        <div class="topbar-title">{{ route.meta.title || '' }}</div>
        <div class="topbar-right">
          <el-dropdown trigger="click">
            <div class="user">
              <el-avatar :size="28" :src="auth.user?.avatarUrl || undefined" style="background: var(--primary)">
                {{ (auth.user?.nickname || auth.user?.username || '?').slice(0, 1).toUpperCase() }}
              </el-avatar>
              <span>{{ auth.user?.nickname || auth.user?.username }}</span>
              <el-tag v-if="auth.isSuperAdmin" size="small" type="danger" effect="light">超级管理员</el-tag>
              <el-tag v-else-if="auth.isAdmin" size="small" type="warning" effect="light">管理员</el-tag>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item @click="router.push('/settings')">账号设置</el-dropdown-item>
                <el-dropdown-item divided @click="logout">
                  <el-icon><SwitchButton /></el-icon> 退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="content">
        <slot />
      </main>

      <footer class="site-footer">
        <a
          class="footer-group footer-link"
          href="https://icp.gov.moe/?keyword=20200501"
          target="_blank"
          rel="noopener noreferrer"
        >
          <img class="footer-icon" src="https://pic.fatcattech.cn/imgs/2023/07/17f6262cdeade6dd.png" alt="萌ICP备" />
          <span>萌ICP备20200501号</span>
        </a>
        <span class="footer-dot">·</span>
        <span class="footer-group">Powered by
          <a class="footer-link" href="https://fatcattech.cn" target="_blank" rel="noopener">肥喵科技</a>
        </span>
        <span class="footer-dot">·</span>
        <a class="footer-link" href="https://maau.top" target="_blank" rel="noopener">肥喵喵的主页</a>
        <span class="footer-dot">·</span>
        <span>🛡️ 本网站已安全运营 {{ uptimeText }}</span>
      </footer>
    </div>
  </div>
</template>

<style scoped>
.shell {
  display: flex;
  min-height: 100vh;
}

.sidebar {
  width: 216px;
  flex: 0 0 216px;
  background: #fff;
  border-right: 1px solid var(--border);
  padding: 18px 14px;
  display: flex;
  flex-direction: column;
  position: sticky;
  top: 0;
  height: 100vh;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 8px 18px;
}

.brand-mark {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  object-fit: cover;
  background: #f2f5ff;
}

.brand-name {
  font-weight: 700;
  font-size: 15px;
}

.brand-sub {
  font-size: 11px;
  color: var(--text-muted);
  letter-spacing: 0.08em;
}

.nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 10px;
  border-radius: 9px;
  color: #46506b;
  font-size: 14px;
  transition: background 0.15s, color 0.15s;
}

.nav-item:hover {
  background: #f2f5ff;
  color: var(--primary);
}

.nav-item.active {
  background: #eef3ff;
  color: var(--primary);
  font-weight: 600;
}

.quota {
  margin-top: auto;
  padding: 12px;
  border-radius: 10px;
  background: #f8fafc;
  border: 1px solid var(--border);
}

.quota-head {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  margin-bottom: 8px;
}

.quota-text {
  font-size: 11px;
  margin-top: 6px;
}

.main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.topbar {
  height: 56px;
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(8px);
  border-bottom: 1px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
  position: sticky;
  top: 0;
  z-index: 20;
}

.topbar-title {
  font-weight: 600;
  font-size: 14px;
}

.user {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  font-size: 14px;
}

.content {
  flex: 1;
  min-width: 0;
}

.site-footer {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 14px 0 18px;
  font-size: 12px;
  color: var(--text-muted);
  user-select: none;
}

.footer-icon {
  width: 16px;
  height: 16px;
  object-fit: contain;
}

.footer-group {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.footer-dot {
  opacity: 0.6;
}

.footer-link {
  color: inherit;
  text-decoration: none;
  transition: color 0.15s;
}

.footer-link:hover {
  color: var(--primary);
}

@media (max-width: 860px) {
  .sidebar {
    display: none;
  }
}
</style>
