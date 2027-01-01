import { createRouter, createWebHistory } from 'vue-router';
import { useAuthStore } from '@/stores/auth';

const routes = [
  { path: '/login', component: () => import('@/views/Login.vue'), meta: { public: true, layout: 'blank' } },
  { path: '/register', component: () => import('@/views/Register.vue'), meta: { public: true, layout: 'blank' } },
  { path: '/forgot-password', component: () => import('@/views/ForgotPassword.vue'), meta: { public: true, layout: 'blank', title: '找回密码' } },
  { path: '/', redirect: '/gallery' },
  { path: '/gallery', component: () => import('@/views/Gallery.vue'), meta: { title: '图库' } },
  { path: '/upload', component: () => import('@/views/Upload.vue'), meta: { title: '上传' } },
  { path: '/albums', component: () => import('@/views/Albums.vue'), meta: { title: '相册' } },
  { path: '/tokens', component: () => import('@/views/Tokens.vue'), meta: { title: 'API 上传' } },
  { path: '/settings', component: () => import('@/views/Settings.vue'), meta: { title: '账号设置' } },
  { path: '/admin', component: () => import('@/views/admin/Dashboard.vue'), meta: { title: '概览', admin: true } },
  { path: '/admin/users', component: () => import('@/views/admin/Users.vue'), meta: { title: '用户管理', admin: true } },
  { path: '/admin/images', component: () => import('@/views/admin/Images.vue'), meta: { title: '全站图片', admin: true, superAdmin: true } },
  { path: '/admin/settings', component: () => import('@/views/admin/SiteSettings.vue'), meta: { title: '站点设置', admin: true, superAdmin: true } },
  { path: '/:pathMatch(.*)*', component: () => import('@/views/NotFound.vue'), meta: { public: true, layout: 'blank' } },
];

const router = createRouter({
  history: createWebHistory(),
  routes,
});

router.beforeEach(async (to) => {
  const auth = useAuthStore();
  if (to.meta.public) {
    if (auth.isLoggedIn && (to.path === '/login' || to.path === '/register' || to.path === '/forgot-password')) {
      return '/gallery';
    }
    return true;
  }
  if (!auth.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } };
  }
  if (!auth.user) {
    try {
      await auth.fetchMe();
    } catch {
      auth.logout();
      return { path: '/login', query: { redirect: to.fullPath } };
    }
  }
  if (to.meta.admin && !auth.isAdmin) return '/gallery';
  if (to.meta.superAdmin && !auth.isSuperAdmin) return '/admin';
  return true;
});

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · 肥喵公益图床` : '肥喵公益图床';
});

export default router;
