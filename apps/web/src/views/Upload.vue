<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { UploadFilled, CopyDocument, RefreshRight } from '@element-plus/icons-vue';
import { api, uploadFile, formatBytes, type Album, type UploadResult, type CopyFormat } from '@/api';
import { COPY_FORMAT_OPTIONS, buildLinkText, copyFormatLabel, copyText } from '@/utils';
import { useAuthStore } from '@/stores/auth';

interface QueueItem {
  id: string;
  file: File;
  status: 'pending' | 'uploading' | 'success' | 'error';
  progress: number;
  result?: UploadResult;
  error?: string;
}

const MAX_CONCURRENT = 3;
const MAX_MB = 20;
const ACCEPT = ['jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp'];

const queue = ref<QueueItem[]>([]);
const dragging = ref(false);
const albums = ref<Album[]>([]);
const albumId = ref<number | null>(null);
const publicVisible = ref(true);
const inputRef = ref<HTMLInputElement>();
const auth = useAuthStore();
/** Mirrors the account preference so copy actions match what 账号设置 says. */
const copyFormat = ref<CopyFormat>('url');

const copyLabel = computed(() => copyFormatLabel(copyFormat.value));

const activeCount = computed(() => queue.value.filter((q) => q.status === 'uploading').length);
const successCount = computed(() => queue.value.filter((q) => q.status === 'success').length);
const failedCount = computed(() => queue.value.filter((q) => q.status === 'error').length);
const totalBytes = computed(() => queue.value.reduce((sum, q) => sum + q.file.size, 0));

function pick() {
  inputRef.value?.click();
}

function addFiles(files: FileList | File[] | null) {
  if (!files) return;
  const list = Array.from(files);
  const rejected: string[] = [];
  for (const file of list) {
    const ext = file.name.split('.').pop()?.toLowerCase() || '';
    if (!ACCEPT.includes(ext)) {
      rejected.push(`${file.name}（格式不支持）`);
      continue;
    }
    if (file.size > MAX_MB * 1024 * 1024) {
      rejected.push(`${file.name}（超过 ${MAX_MB}MB）`);
      continue;
    }
    queue.value.push({
      id: `${Date.now()}-${Math.random().toString(36).slice(2)}`,
      file,
      status: 'pending',
      progress: 0,
    });
  }
  if (rejected.length) ElMessage.warning(`已跳过 ${rejected.length} 个文件`);
  pump();
}

function onInput(e: Event) {
  const input = e.target as HTMLInputElement;
  addFiles(input.files);
  input.value = '';
}

function onDrop(e: DragEvent) {
  dragging.value = false;
  addFiles(e.dataTransfer?.files ?? null);
}

function onPaste(e: ClipboardEvent) {
  const files = e.clipboardData?.files;
  if (files && files.length) {
    addFiles(files);
    ElMessage.success('已从剪贴板添加图片');
  }
}

async function run(item: QueueItem) {
  item.status = 'uploading';
  item.progress = 0;
  try {
    const result = await uploadFile(item.file, {
      albumId: albumId.value,
      publicVisible: publicVisible.value,
      onProgress: (p) => {
        item.progress = p;
      },
    });
    item.result = result;
    item.progress = 100;
    item.status = 'success';
  } catch (err: any) {
    item.status = 'error';
    item.error = err?.response?.data?.message || '上传失败';
  } finally {
    // 当前任务结束后补位，否则超过并发数(3)的后续图片会永远停留在「等待」
    pump();
  }
}

async function pump() {
  while (activeCount.value < MAX_CONCURRENT) {
    const next = queue.value.find((q) => q.status === 'pending');
    if (!next) break;
    run(next);
  }
}

function retry(item: QueueItem) {
  item.status = 'pending';
  item.error = undefined;
  pump();
}

function remove(item: QueueItem) {
  queue.value = queue.value.filter((q) => q.id !== item.id);
}

function clearDone() {
  queue.value = queue.value.filter((q) => q.status !== 'success');
}

function copyAll() {
  const done = queue.value.filter((q) => q.status === 'success' && q.result);
  if (!done.length) return ElMessage.warning('还没有上传成功的图片');
  const text = done.map((q) => buildLinkText(q.result!, copyFormat.value)).join('\n');
  copyText(text, `已复制 ${done.length} 条${copyLabel.value}`);
}

function copyOne(item: QueueItem) {
  if (!item.result) return;
  copyText(buildLinkText(item.result, copyFormat.value), `${copyLabel.value}已复制`);
}

/** Keeps the upload page in sync with 账号设置 without an extra trip there. */
async function onFormatChange(value: CopyFormat) {
  try {
    const updated = await api.updateProfile({ copyFormat: value });
    if (auth.user) auth.user = updated;
    ElMessage.success(`默认复制格式已设为「${copyFormatLabel(value)}」`);
  } catch {
    copyFormat.value = (auth.user?.copyFormat as CopyFormat) || 'url';
  }
}

onMounted(async () => {
  window.addEventListener('paste', onPaste);
  if (!auth.user) await auth.fetchMe().catch(() => null);
  copyFormat.value = (auth.user?.copyFormat as CopyFormat) || 'url';
  albums.value = await api.albums().catch(() => []);
});

onUnmounted(() => window.removeEventListener('paste', onPaste));
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">上传图片</h1>
        <div class="page-sub">支持拖拽、点击选择或直接 Ctrl+V 粘贴，最多 {{ MAX_MB }}MB / 张</div>
      </div>
      <div class="tools">
        <el-select v-model="albumId" placeholder="上传到相册" clearable style="width: 160px">
          <el-option v-for="a in albums" :key="a.id" :label="a.name" :value="a.id" />
        </el-select>
        <el-switch v-model="publicVisible" active-text="公开直链" />
      </div>
    </div>

    <div
      class="dropzone"
      :class="{ dragging }"
      @dragover.prevent="dragging = true"
      @dragleave.prevent="dragging = false"
      @drop.prevent="onDrop"
      @click="pick"
    >
      <el-icon :size="42" color="#3b6ef5"><UploadFilled /></el-icon>
      <div class="dz-title">拖拽图片到这里</div>
      <div class="dz-sub muted">或点击选择文件 · 支持 {{ ACCEPT.join(' / ') }}</div>
      <input ref="inputRef" type="file" multiple :accept="ACCEPT.map((e) => '.' + e).join(',')" hidden @change="onInput" />
    </div>

    <div v-if="queue.length" class="panel card">
      <div class="panel-head">
        <div class="muted">
          共 {{ queue.length }} 个 · 成功 {{ successCount }} · 失败 {{ failedCount }} · {{ formatBytes(totalBytes) }}
        </div>
        <div class="panel-actions">
          <el-select v-model="copyFormat" size="small" style="width: 118px" @change="onFormatChange">
            <el-option v-for="o in COPY_FORMAT_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-button size="small" :icon="CopyDocument" @click="copyAll">复制全部 · {{ copyLabel }}</el-button>
          <el-button size="small" @click="clearDone">清除已完成</el-button>
        </div>
      </div>

      <div v-for="item in queue" :key="item.id" class="row">
        <img v-if="item.result" :src="item.result.thumbUrl" class="row-thumb" alt="" />
        <div v-else class="row-thumb placeholder" />
        <div class="row-main">
          <div class="row-name">{{ item.file.name }}</div>
          <div class="row-sub muted">{{ formatBytes(item.file.size) }}</div>
          <el-progress
            v-if="item.status === 'uploading'"
            :percentage="item.progress"
            :stroke-width="4"
            style="margin-top: 6px"
          />
          <div v-if="item.status === 'error'" class="row-error">{{ item.error }}</div>
        </div>
        <div class="row-actions">
          <el-tag v-if="item.status === 'success'" type="success" size="small">完成</el-tag>
          <el-tag v-else-if="item.status === 'error'" type="danger" size="small">失败</el-tag>
          <el-tag v-else-if="item.status === 'pending'" type="info" size="small">等待</el-tag>
          <el-tag v-else size="small">上传中</el-tag>

          <el-button
            v-if="item.status === 'success' && item.result"
            size="small"
            text
            :icon="CopyDocument"
            :title="`复制${copyLabel}`"
            @click="copyOne(item)"
          />
          <el-button v-if="item.status === 'error'" size="small" text :icon="RefreshRight" @click="retry(item)" />
          <el-button size="small" text type="danger" @click="remove(item)">移除</el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tools {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.dropzone {
  border: 1.5px dashed #c9d3e6;
  border-radius: 14px;
  background: #fff;
  padding: 48px 24px;
  text-align: center;
  cursor: pointer;
  transition: border-color 0.18s, background 0.18s, transform 0.18s;
}

.dropzone:hover,
.dropzone.dragging {
  border-color: var(--primary);
  background: #f5f8ff;
}

.dz-title {
  font-size: 16px;
  font-weight: 600;
  margin-top: 10px;
}

.dz-sub {
  font-size: 13px;
  margin-top: 6px;
}

.panel {
  margin-top: 18px;
  padding: 14px 16px;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--border);
  gap: 10px;
  flex-wrap: wrap;
}

.panel-actions {
  display: flex;
  gap: 8px;
}

.row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid #f1f3f7;
}

.row:last-child {
  border-bottom: none;
}

.row-thumb {
  width: 44px;
  height: 44px;
  border-radius: 8px;
  object-fit: cover;
  background: #f0f3f8;
  flex: 0 0 44px;
}

.row-main {
  flex: 1;
  min-width: 0;
}

.row-name {
  font-size: 13px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.row-sub {
  font-size: 11px;
  margin-top: 2px;
}

.row-error {
  font-size: 12px;
  color: #f56c6c;
  margin-top: 4px;
}

.row-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}
</style>
