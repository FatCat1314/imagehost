<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { Download, TopRight, ArrowRight, Refresh, QuestionFilled } from '@element-plus/icons-vue';
import AccessLogsPanel from '@/components/admin/AccessLogsPanel.vue';
import { api, type AccessLogRow, type RankItem, type RanksRes } from '@/api';

type RangeKey = '1h' | '24h' | '7d' | '30d' | 'custom';

const loading = ref(false);
const range = ref<RangeKey>('24h');
const customRange = ref<[Date, Date] | null>(null);
const data = ref<RanksRes | null>(null);
const logs = ref<AccessLogRow[]>([]);
const logsTotal = ref(0);
const logsPanel = ref<InstanceType<typeof AccessLogsPanel> | null>(null);
const dialogVisible = ref(false);
const activeKey = ref<CardKey | null>(null);

const HOUR = 3600 * 1000;
const RANGE_OPTIONS: { label: string; value: RangeKey }[] = [
  { label: '近 1 小时', value: '1h' },
  { label: '近 24 小时', value: '24h' },
  { label: '近 7 天', value: '7d' },
  { label: '近 30 天', value: '30d' },
  { label: '自定义', value: 'custom' },
];
const RANGE_MS: Partial<Record<RangeKey, number>> = {
  '1h': 1 * HOUR,
  '24h': 24 * HOUR,
  '7d': 7 * 24 * HOUR,
  '30d': 30 * 24 * HOUR,
};
const DEFAULT_TIME: [Date, Date] = [new Date(2000, 0, 1, 0, 0, 0), new Date(2000, 0, 1, 23, 59, 59)];

const CARDS = [
  { key: 'ip', title: '客户端 IP 排行', tip: '' },
  { key: 'referer', title: 'Referer 排行', tip: '' },
  { key: 'image', title: '图片 ID 排行', tip: '点击条目在新标签页打开图片' },
  { key: 'browser', title: '客户端浏览器排行', tip: '' },
  { key: 'device', title: '客户端设备类型排行', tip: '' },
  { key: 'os', title: '客户端操作系统排行', tip: '' },
  { key: 'userAgent', title: 'User-Agent 排行', tip: '' },
  { key: 'logs', title: '访问记录', tip: '图片访问明细 · 数据保存 180 天 · 点击图片在新标签页打开' },
] as const;

type CardKey = (typeof CARDS)[number]['key'];
type RankCardKey = Exclude<CardKey, 'logs'>;

const activeCard = computed(() => CARDS.find((c) => c.key === activeKey.value) || null);
const modalTip = computed(() => {
  const card = activeCard.value;
  if (!card) return '';
  return card.tip || `按图片访问日志统计，共 ${items(card.key as RankCardKey).length} 条，占比基于 ${data.value?.totalViews ?? 0} 次访问`;
});

function fmtTime(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`;
}

const rangeLabel = computed(() => {
  if (range.value !== 'custom') {
    return RANGE_OPTIONS.find((o) => o.value === range.value)?.label || '近 24 小时';
  }
  if (customRange.value && customRange.value.length === 2) {
    return `自定义 ${fmtTime(customRange.value[0])} ~ ${fmtTime(customRange.value[1])}`;
  }
  return '自定义';
});

function windowParams(): { from?: number; to?: number } {
  if (range.value === 'custom') {
    if (customRange.value && customRange.value.length === 2) {
      return { from: customRange.value[0].getTime(), to: customRange.value[1].getTime() };
    }
    const now = Date.now();
    return { from: now - 24 * HOUR, to: now };
  }
  return { from: Date.now() - (RANGE_MS[range.value] ?? 24 * HOUR) };
}

function items(key: RankCardKey): RankItem[] {
  return (data.value && data.value[key]) || [];
}

function maxOf(key: RankCardKey): number {
  return items(key).reduce((m, i) => Math.max(m, i.count), 0);
}

function percent(count: number): string {
  const total = data.value?.totalViews || 0;
  return total > 0 ? ((count / total) * 100).toFixed(2) : '0.00';
}

function hasMore(key: CardKey): boolean {
  return key === 'logs' ? logsTotal.value > 5 : items(key).length > 5;
}

function openModal(key: CardKey) {
  activeKey.value = key;
  dialogVisible.value = true;
}

async function loadLogs() {
  const res = await api.adminLogs({ page: 1, size: 5 });
  logs.value = res.items;
  logsTotal.value = res.total;
}

async function load() {
  loading.value = true;
  try {
    await Promise.all([
      api.adminRanks({ ...windowParams(), limit: 20 }).then((r) => { data.value = r; }),
      loadLogs(),
    ]);
  } finally {
    loading.value = false;
  }
}

async function refreshModal() {
  await loadLogs();
  await logsPanel.value?.load();
}

function onRangeChange(val: RangeKey) {
  if (val === 'custom' && !customRange.value) {
    const now = new Date();
    customRange.value = [new Date(now.getTime() - 24 * HOUR), now];
  }
  load();
}

function downloadCsv(key: RankCardKey, title: string) {
  const rows = [['名称', '访问次数', '占比', '链接'], ...items(key).map((i) => [
    i.label,
    String(i.count),
    `${percent(i.count)}%`,
    i.url || '',
  ])];
  const csv = '\uFEFF' + rows.map((r) => r.map((v) => `"${v.replace(/"/g, '""')}"`).join(',')).join('\r\n');
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = `${title}-${new Date().toISOString().slice(0, 10)}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

onMounted(load);
</script>

<template>
  <div class="rank-board" v-loading="loading">
    <div class="rank-head">
      <div>
        <h3>访问排行</h3>
        <div class="muted rank-sub">
          统计口径：图片访问日志 · 数据至少保留 {{ data?.retentionDays ?? 180 }} 天 ·
          排行范围 {{ rangeLabel }}（{{ data?.totalViews ?? 0 }} 次访问）
        </div>
      </div>
      <div class="rank-actions">
        <el-select v-model="range" size="small" class="range-select" @change="onRangeChange">
          <el-option v-for="o in RANGE_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <el-date-picker
          v-if="range === 'custom'"
          v-model="customRange"
          type="datetimerange"
          size="small"
          class="custom-range"
          range-separator="至"
          start-placeholder="开始日期时间"
          end-placeholder="结束日期时间"
          format="YYYY-MM-DD HH:mm"
          :default-time="DEFAULT_TIME"
          @change="load"
        />
        <el-button size="small" :icon="Refresh" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="rank-grid">
      <div v-for="card in CARDS" :key="card.key" class="card rank-card">
        <div class="rank-card-head">
          <h4>{{ card.title }}</h4>
          <el-tooltip v-if="card.key !== 'logs'" :content="`导出${card.title} CSV`" placement="top">
            <el-button text size="small" :icon="Download" @click="downloadCsv(card.key, card.title)" />
          </el-tooltip>
        </div>
        <div v-if="card.tip" class="muted rank-tip">{{ card.tip }}</div>

        <!-- 访问记录预览 -->
        <template v-if="card.key === 'logs'">
          <div v-if="logs.length === 0" class="rank-empty muted">暂无数据</div>
          <div v-else class="log-preview-list">
            <div v-for="log in logs" :key="log.id" class="log-preview-row">
              <div class="rank-row-top">
                <a
                  class="rank-label rank-link"
                  :href="`/i/${log.imageId}`"
                  target="_blank"
                  rel="noopener noreferrer"
                  :title="`#${log.imageId}${log.imageName ? ' ' + log.imageName : ''}（新标签页打开）`"
                >
                  <span class="label-text">#{{ log.imageId }} {{ log.imageName }}</span>
                  <el-icon class="ext-icon"><TopRight /></el-icon>
                </a>
                <span class="rank-value muted">{{ fmtTime(new Date(log.createdAt)) }}</span>
              </div>
              <div class="log-preview-meta muted">
                {{ log.ownerName || `已注销用户 #${log.ownerId}` }} · {{ log.ip || '未知' }} · {{ log.browser || '未知' }}
              </div>
            </div>
          </div>
        </template>

        <!-- 排行条目 -->
        <template v-else>
          <div v-if="items(card.key).length === 0" class="rank-empty muted">暂无数据</div>
          <div v-else class="rank-list">
            <div v-for="item in items(card.key).slice(0, 5)" :key="item.label" class="rank-row">
              <div class="rank-row-top">
                <a
                  v-if="item.url"
                  class="rank-label rank-link"
                  :href="item.url"
                  target="_blank"
                  rel="noopener noreferrer"
                  :title="`${item.label}（新标签页打开）`"
                >
                  <span class="label-text">{{ item.label }}</span>
                  <el-icon class="ext-icon"><TopRight /></el-icon>
                </a>
                <span v-else class="rank-label" :title="item.label">{{ item.label }}</span>
                <span class="rank-value muted">{{ item.count }} 次 ({{ percent(item.count) }}%)</span>
              </div>
              <a
                v-if="item.url"
                class="rank-bar-link"
                :href="item.url"
                target="_blank"
                rel="noopener noreferrer"
                :title="`打开 ${item.label}`"
              >
                <div class="rank-bar">
                  <div class="rank-bar-fill" :style="{ width: `${Math.max(1, (item.count / maxOf(card.key)) * 100)}%` }" />
                </div>
              </a>
              <div v-else class="rank-bar">
                <div class="rank-bar-fill" :style="{ width: `${Math.max(1, (item.count / maxOf(card.key)) * 100)}%` }" />
              </div>
            </div>
          </div>
        </template>

        <div v-if="hasMore(card.key)" class="rank-more">
          <button type="button" class="rank-more-link" @click="openModal(card.key)">
            查看更多
            <el-icon class="more-icon"><ArrowRight /></el-icon>
          </button>
        </div>
      </div>
    </div>

    <el-dialog
      v-model="dialogVisible"
      class="rank-modal"
      :class="{ 'rank-modal-wide': activeKey === 'logs' }"
      :width="activeKey === 'logs' ? 'min(80vw, 1100px)' : 'min(60vw, 680px)'"
      align-center
      modal-class="rank-modal-overlay"
      :show-close="false"
      destroy-on-close
    >
      <template #header>
        <div class="rank-modal-header">
          <div class="rank-modal-title">
            <span>{{ activeCard?.title }}</span>
            <el-tooltip :content="modalTip" placement="top">
              <el-icon class="rank-modal-tip"><QuestionFilled /></el-icon>
            </el-tooltip>
          </div>
          <el-tooltip v-if="activeKey === 'logs'" content="刷新访问记录" placement="top">
            <el-button text :icon="Refresh" @click="refreshModal" />
          </el-tooltip>
          <el-tooltip v-else-if="activeCard" :content="`导出${activeCard.title} CSV`" placement="top">
            <el-button text :icon="Download" @click="downloadCsv(activeCard.key as RankCardKey, activeCard.title)" />
          </el-tooltip>
        </div>
      </template>

      <AccessLogsPanel v-if="activeKey === 'logs'" ref="logsPanel" />

      <div v-else-if="activeCard" class="rank-modal-body">
        <div v-for="item in items(activeCard.key as RankCardKey)" :key="item.label" class="rank-row">
          <div class="rank-row-top">
            <a
              v-if="item.url"
              class="rank-label rank-link"
              :href="item.url"
              target="_blank"
              rel="noopener noreferrer"
              :title="`${item.label}（新标签页打开）`"
            >
              <span class="label-text">{{ item.label }}</span>
              <el-icon class="ext-icon"><TopRight /></el-icon>
            </a>
            <span v-else class="rank-label" :title="item.label">{{ item.label }}</span>
            <span class="rank-value muted">{{ item.count }} 次 ({{ percent(item.count) }}%)</span>
          </div>
          <a
            v-if="item.url"
            class="rank-bar-link"
            :href="item.url"
            target="_blank"
            rel="noopener noreferrer"
            :title="`打开 ${item.label}`"
          >
            <div class="rank-bar">
              <div class="rank-bar-fill" :style="{ width: `${Math.max(1, (item.count / maxOf(activeCard.key as RankCardKey)) * 100)}%` }" />
            </div>
          </a>
          <div v-else class="rank-bar">
            <div class="rank-bar-fill" :style="{ width: `${Math.max(1, (item.count / maxOf(activeCard.key as RankCardKey)) * 100)}%` }" />
          </div>
        </div>
      </div>

      <template #footer>
        <el-button type="primary" class="rank-modal-close" @click="dialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.rank-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.rank-head h3 {
  margin: 0;
  font-size: 16px;
}

.rank-sub {
  font-size: 12px;
  margin-top: 4px;
}

.rank-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.range-select {
  width: 124px;
}

.custom-range {
  width: 350px;
}

.rank-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.rank-card {
  padding: 16px 18px;
  min-height: 240px;
  display: flex;
  flex-direction: column;
}

.rank-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.rank-card-head h4 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.rank-tip {
  font-size: 11px;
  margin-top: 2px;
}

.rank-list,
.log-preview-list {
  margin-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.rank-row-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: 12px;
  margin-bottom: 4px;
}

.rank-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text);
}

.rank-link {
  color: var(--primary);
  text-decoration: none;
}

.rank-link:hover .label-text {
  text-decoration: underline;
}

.label-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ext-icon {
  flex: 0 0 auto;
  font-size: 11px;
}

.rank-value {
  flex: 0 0 auto;
  font-size: 12px;
}

.log-preview-meta {
  font-size: 11px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rank-bar {
  height: 4px;
  border-radius: 2px;
  background: #eef1f6;
  overflow: hidden;
}

.rank-bar-fill {
  height: 100%;
  border-radius: 2px;
  background: var(--primary);
  transition: width 0.25s ease;
}

.rank-bar-link {
  display: block;
}

.rank-bar-link:hover .rank-bar-fill {
  background: #2563eb;
}

.rank-empty {
  margin: 40px 0;
  text-align: center;
  font-size: 13px;
}

.rank-more {
  margin-top: auto;
  padding-top: 14px;
  display: flex;
  justify-content: center;
}

.rank-more-link {
  border: 0;
  background: none;
  padding: 4px 8px;
  font-size: 12px;
  color: var(--text-muted);
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.rank-more-link:hover {
  color: var(--primary);
}

.more-icon {
  font-size: 11px;
}

.rank-modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.rank-modal-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
  color: var(--text);
}

.rank-modal-tip {
  font-size: 13px;
  color: #9aa3b2;
  cursor: help;
}

.rank-modal-body {
  padding: 0 24px 10px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.rank-modal-close {
  min-width: 76px;
  border-radius: 2px;
}

@media (max-width: 1000px) {
  .rank-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 600px) {
  .custom-range {
    width: 100%;
  }
}
</style>

<style>
.rank-modal.el-dialog {
  border-radius: 2px;
  max-width: calc(100vw - 32px);
  max-height: calc(100vh - 48px);
  margin: 24px auto !important;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.rank-modal .el-dialog__header {
  margin-right: 0;
  padding: 20px 24px 14px;
  flex: 0 0 auto;
}

.rank-modal .el-dialog__body {
  padding: 0;
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
}

.rank-modal-wide .el-dialog__body {
  padding: 0 20px 4px;
}

.rank-modal .el-dialog__footer {
  padding: 20px 24px 24px;
  text-align: center;
  flex: 0 0 auto;
}

.rank-modal-overlay .el-overlay-dialog {
  overflow: hidden;
}

@media (max-width: 900px) {
  .rank-modal.el-dialog {
    width: calc(100vw - 24px) !important;
  }
}
</style>
