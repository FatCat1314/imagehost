<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { CopyDocument } from '@element-plus/icons-vue';
import { api, type Album, type ImageItem, type CopyFormat, formatBytes, formatDate } from '@/api';
import { copyText, download } from '@/utils';
import { useAuthStore } from '@/stores/auth';

const props = defineProps<{
  image: ImageItem | null;
  albums?: Album[];
  /** Admin-only: show uploader IP / browser / OS / UA fingerprints. */
  showUploadMeta?: boolean;
}>();

const emit = defineEmits<{
  (e: 'close'): void;
  (e: 'updated', image: ImageItem): void;
  (e: 'deleted', id: number): void;
}>();

const auth = useAuthStore();

const name = ref('');
const albumId = ref<number | null>(null);
const publicVisible = ref(true);
const saving = ref(false);
const tab = ref('url');

/** Maps the account's copy format onto the tab key used in the template. */
const TAB_OF: Record<CopyFormat, string> = {
  url: 'url',
  markdown: 'md',
  html: 'html',
  bbcode: 'bb',
  thumb: 'thumb',
};

const preferredTab = computed(() => TAB_OF[(auth.user?.copyFormat as CopyFormat) || 'url'] ?? 'url');

watch(
  () => props.image,
  (img) => {
    if (!img) return;
    name.value = img.name;
    albumId.value = img.albumId ?? null;
    publicVisible.value = img.publicVisible;
    tab.value = preferredTab.value;
  },
  { immediate: true },
);

const visible = computed({
  get: () => Boolean(props.image),
  set: (v: boolean) => {
    if (!v) emit('close');
  },
});

const links = computed(() => {
  const img = props.image;
  if (!img) return [] as { key: string; label: string; value: string }[];
  return [
    { key: 'url', label: '直链', value: img.url },
    { key: 'md', label: 'Markdown', value: `![${img.name}](${img.url})` },
    { key: 'html', label: 'HTML', value: `<img src="${img.url}" alt="${img.name}" />` },
    { key: 'bb', label: 'BBCode', value: `[img]${img.url}[/img]` },
    { key: 'thumb', label: '缩略图', value: img.thumbUrl },
  ];
});

async function save() {
  if (!props.image) return;
  saving.value = true;
  try {
    const updated = await api.updateImage(props.image.id, {
      name: name.value.trim() || props.image.name,
      albumId: albumId.value ?? 0,
      publicVisible: publicVisible.value,
    });
    emit('updated', updated);
    ElMessage.success('已保存');
  } finally {
    saving.value = false;
  }
}

async function remove() {
  if (!props.image) return;
  await ElMessageBox.confirm('删除后链接将立即失效，且无法恢复', '确认删除', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  });
  await api.deleteImage(props.image.id);
  ElMessage.success('已删除');
  emit('deleted', props.image.id);
}
</script>

<template>
  <el-drawer v-model="visible" size="480px" :with-header="false" destroy-on-close>
    <div v-if="image" class="detail">
      <div class="preview">
        <img :src="image.url" :alt="image.name" />
      </div>

      <div class="section">
        <el-input v-model="name" placeholder="图片名称">
          <template #append>
            <el-button :loading="saving" @click="save">保存</el-button>
          </template>
        </el-input>
      </div>

      <div class="section">
        <div class="label">分享链接</div>
        <el-tabs v-model="tab" class="link-tabs">
          <el-tab-pane v-for="l in links" :key="l.key" :label="l.label" :name="l.key">
            <div class="link-row">
              <el-input :model-value="l.value" readonly size="small" />
              <el-button size="small" :icon="CopyDocument" @click="copyText(l.value)">复制</el-button>
            </div>
          </el-tab-pane>
        </el-tabs>
        <div class="hint muted">
          私有图片的链接只对已登录的本人可见；关闭私有后会生成公开直链。
        </div>
      </div>

      <div class="section form">
        <div class="row">
          <span class="label">公开直链</span>
          <el-switch v-model="publicVisible" />
        </div>
        <div class="row">
          <span class="label">所属相册</span>
          <el-select v-model="albumId" placeholder="未分组" clearable style="width: 190px">
            <el-option v-for="a in albums || []" :key="a.id" :label="a.name" :value="a.id" />
          </el-select>
        </div>
        <div class="row">
          <span class="label">尺寸</span>
          <span class="mono muted">{{ image.width || '-' }} × {{ image.height || '-' }}</span>
        </div>
        <div class="row">
          <span class="label">大小</span>
          <span class="mono muted">{{ formatBytes(image.sizeBytes) }} · {{ image.mimeType }}</span>
        </div>
        <div class="row">
          <span class="label">上传时间</span>
          <span class="muted">{{ formatDate(image.createdAt) }}</span>
        </div>
        <div class="row">
          <span class="label">访问次数</span>
          <span class="muted">{{ image.views }}</span>
        </div>
      </div>

      <div v-if="showUploadMeta" class="section meta">
        <div class="meta-head">
          <span class="meta-title">上传者信息</span>
          <el-tag size="small" type="warning">仅管理员可见</el-tag>
        </div>
        <div class="row">
          <span class="label">上传者</span>
          <span class="muted">
            {{ image.ownerName || '未知' }}
            <span class="mono dim">#{{ image.ownerId }}</span>
          </span>
        </div>
        <div class="row">
          <span class="label">IP 地址</span>
          <span class="mono muted">{{ image.uploadIp || '未记录' }}</span>
        </div>
        <div class="row">
          <span class="label">代理 / VPN 链路</span>
          <span class="mono muted">{{ image.uploadIpChain || '无代理痕迹' }}</span>
        </div>
        <div class="row">
          <span class="label">浏览器</span>
          <span class="muted">{{ image.uploadBrowser || '未知' }}</span>
        </div>
        <div class="row">
          <span class="label">操作系统</span>
          <span class="muted">{{ image.uploadOs || '未知' }}</span>
        </div>
        <div class="row ua-row">
          <span class="label">User-Agent</span>
          <div class="ua-text mono">{{ image.uploadUa || '未记录' }}</div>
        </div>
      </div>

      <div class="actions">
        <el-button @click="download(image.url, image.name)">下载原图</el-button>
        <el-button type="danger" plain @click="remove">删除图片</el-button>
      </div>
    </div>
  </el-drawer>
</template>

<style scoped>
.detail {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.preview {
  background: repeating-conic-gradient(#f3f5f9 0% 25%, #fff 0% 50%) 50% / 18px 18px;
  border: 1px solid var(--border);
  border-radius: 10px;
  overflow: hidden;
  display: grid;
  place-items: center;
  min-height: 220px;
  max-height: 380px;
}

.preview img {
  max-width: 100%;
  max-height: 380px;
  object-fit: contain;
  display: block;
}

.label {
  font-size: 13px;
  color: var(--text-muted);
}

.section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.link-row {
  display: flex;
  gap: 8px;
}

.hint {
  font-size: 12px;
  line-height: 1.6;
}

.form {
  gap: 12px;
  border-top: 1px solid var(--border);
  padding-top: 14px;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 13px;
  min-height: 28px;
}

.actions {
  display: flex;
  gap: 10px;
  border-top: 1px solid var(--border);
  padding-top: 16px;
}

.meta {
  gap: 10px;
  border-top: 1px solid var(--border);
  padding-top: 14px;
}

.meta-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.meta-title {
  font-size: 13px;
  font-weight: 600;
}

.meta .row {
  align-items: flex-start;
}

.ua-row {
  flex-direction: column;
  align-items: stretch !important;
  gap: 6px;
}

.ua-text {
  font-size: 11px;
  line-height: 1.6;
  color: var(--text-muted);
  background: #f6f8fb;
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 8px 10px;
  word-break: break-all;
  max-height: 96px;
  overflow-y: auto;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}

.dim {
  opacity: 0.6;
}
</style>
