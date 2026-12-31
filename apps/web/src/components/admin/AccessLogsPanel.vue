<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { ArrowLeft, ArrowRight, TopRight } from '@element-plus/icons-vue';
import { api, type AccessLogRow } from '@/api';

const loading = ref(false);
const rows = ref<AccessLogRow[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(10);
const jumpText = ref('1');
watch(page, (p) => { jumpText.value = String(p); });

const lastPage = computed(() => Math.max(1, Math.ceil(total.value / size.value)));

/** Always show 1 ... [three nearby pages] ... lastPage (compact, no jump-to-page box). */
const middlePages = computed<number[]>(() => {
  const last = lastPage.value;
  const p = page.value;
  if (last <= 5) return Array.from({ length: Math.max(0, last - 2) }, (_, i) => i + 2);
  if (p <= 3) return [2, 3];
  if (p >= last - 2) return [last - 2, last - 1];
  return [p - 1, p, p + 1];
});
const showHeadGap = computed(() => {
  const first = middlePages.value[0];
  return first !== undefined && first > 2;
});
const showTailGap = computed(() => {
  const arr = middlePages.value;
  const end = arr[arr.length - 1];
  return end !== undefined && end < lastPage.value - 1;
});

function fmtTime(s: string): string {
  const d = new Date(s);
  if (Number.isNaN(d.getTime())) return s;
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
}

async function load() {
  loading.value = true;
  try {
    const res = await api.adminLogs({ page: page.value, size: size.value });
    rows.value = res.items;
    total.value = res.total;
    if (page.value > Math.max(1, Math.ceil(res.total / size.value))) {
      page.value = 1;
      await load();
      return;
    }
  } finally {
    loading.value = false;
  }
}

function onPage(p: number) {
  if (p < 1 || p > lastPage.value || p === page.value) return;
  page.value = p;
  load();
}

function onSize(s: number) {
  size.value = s;
  page.value = 1;
  load();
}

function onJump() {
  const n = parseInt(jumpText.value, 10);
  if (!Number.isFinite(n)) {
    jumpText.value = String(page.value);
    return;
  }
  const target = Math.max(1, Math.min(lastPage.value, n));
  jumpText.value = String(target);
  onPage(target);
}

defineExpose({ load });
onMounted(load);
</script>

<template>
  <div class="logs-table" v-loading="loading">
    <el-table :data="rows" size="small" stripe empty-text="暂无访问记录" style="width: 100%">
      <el-table-column label="访问时间" width="140">
        <template #default="{ row }">
          <span class="log-time">{{ fmtTime(row.createdAt) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="图片" min-width="130">
        <template #default="{ row }">
          <a
            class="image-link"
            :href="`/i/${row.imageId}`"
            target="_blank"
            rel="noopener noreferrer"
            :title="`#${row.imageId}${row.imageName ? ' ' + row.imageName : ''}（新标签页打开）`"
          >
            <span>#{{ row.imageId }}</span>
            <span v-if="row.imageName" class="image-name">{{ row.imageName }}</span>
            <el-icon class="ext-icon"><TopRight /></el-icon>
          </a>
        </template>
      </el-table-column>
      <el-table-column prop="ownerName" label="图片用户" width="95" show-overflow-tooltip>
        <template #default="{ row }">{{ row.ownerName || `已注销用户 #${row.ownerId}` }}</template>
      </el-table-column>
      <el-table-column prop="ip" label="客户端 IP" width="115" show-overflow-tooltip>
        <template #default="{ row }">{{ row.ip || '未知' }}</template>
      </el-table-column>
      <el-table-column label="浏览器 / 系统" min-width="120" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.browser || '未知' }} · {{ row.os || '未知' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="referer" label="Referer" min-width="110" show-overflow-tooltip>
        <template #default="{ row }">{{ row.referer || '直接访问' }}</template>
      </el-table-column>
      <el-table-column prop="userAgent" label="User-Agent" min-width="110" show-overflow-tooltip>
        <template #default="{ row }">{{ row.userAgent || '未知' }}</template>
      </el-table-column>
    </el-table>

    <div class="logs-pager">
      <span class="muted pager-total">共 {{ total }} 条</span>
      <el-select v-model="size" size="small" class="pager-size" @change="onSize">
        <el-option v-for="n in [10, 20, 50, 100]" :key="n" :label="`${n}条/页`" :value="n" />
      </el-select>
      <div class="pager-btns">
        <button type="button" class="pager-btn" :disabled="page <= 1" aria-label="上一页" @click="onPage(page - 1)">
          <el-icon><ArrowLeft /></el-icon>
        </button>
        <button type="button" class="pager-btn" :class="{ active: page === 1 }" @click="onPage(1)">1</button>
        <span v-if="showHeadGap" class="pager-gap">…</span>
        <button
          v-for="n in middlePages"
          :key="n"
          type="button"
          class="pager-btn"
          :class="{ active: page === n }"
          @click="onPage(n)"
        >{{ n }}</button>
        <span v-if="showTailGap" class="pager-gap">…</span>
        <button
          v-if="lastPage > 1"
          type="button"
          class="pager-btn"
          :class="{ active: page === lastPage }"
          @click="onPage(lastPage)"
        >{{ lastPage }}</button>
        <button type="button" class="pager-btn" :disabled="page >= lastPage" aria-label="下一页" @click="onPage(page + 1)">
          <el-icon><ArrowRight /></el-icon>
        </button>
      </div>
      <span class="muted pager-jump-label">前往</span>
      <el-input
        v-model="jumpText"
        size="small"
        class="pager-jump"
        @keydown.enter.prevent="onJump"
        @blur="onJump"
      />
      <span class="muted pager-jump-label">页</span>
    </div>
  </div>
</template>

<style scoped>
.image-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
  color: var(--primary);
}

.image-link:hover .image-name {
  text-decoration: underline;
}

.image-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ext-icon {
  flex: 0 0 auto;
  font-size: 11px;
}

.log-time {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.logs-pager {
  margin-top: 14px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  flex-wrap: wrap;
}

.pager-total {
  font-size: 12px;
}

.pager-size {
  width: 94px;
}

.pager-btns {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.pager-btn {
  min-width: 30px;
  height: 28px;
  padding: 0 6px;
  border: 1px solid #e4e7ed;
  border-radius: 2px;
  background: #f4f4f5;
  color: #606266;
  font-size: 12px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.pager-btn:hover:not(:disabled):not(.active) {
  color: var(--primary);
  border-color: var(--primary);
}

.pager-btn.active {
  background: var(--primary);
  border-color: var(--primary);
  color: #fff;
}

.pager-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.pager-gap {
  padding: 0 2px;
  color: #909399;
  font-size: 12px;
}

.pager-jump-label {
  font-size: 12px;
}

.pager-jump {
  width: 52px;
}

.pager-jump :deep(.el-input__wrapper) {
  min-height: 28px;
  padding: 0 6px;
}

.pager-jump :deep(.el-input__inner) {
  text-align: center;
  font-size: 12px;
}
</style>
