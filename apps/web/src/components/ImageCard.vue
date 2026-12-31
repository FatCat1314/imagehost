<script setup lang="ts">
import { computed } from 'vue';
import { CopyDocument, View, Delete, Lock } from '@element-plus/icons-vue';
import { type ImageItem, type CopyFormat, formatBytes } from '@/api';
import { buildLinkText, copyFormatLabel, copyText } from '@/utils';
import { useAuthStore } from '@/stores/auth';

const auth = useAuthStore();

const props = defineProps<{
  image: ImageItem;
  selectable?: boolean;
  selected?: boolean;
  showOwner?: boolean;
}>();

const emit = defineEmits<{
  (e: 'open', image: ImageItem): void;
  (e: 'delete', image: ImageItem): void;
  (e: 'select', image: ImageItem): void;
}>();

/** The account's preferred link format (直链 / Markdown / HTML / BBCode / 缩略图). */
const format = computed<CopyFormat>(() => (auth.user?.copyFormat as CopyFormat) || 'url');

function copy() {
  copyText(buildLinkText(props.image, format.value), `${copyFormatLabel(format.value)}已复制`);
}

const ratio = computed(() => {
  const w = props.image.width || 4;
  const h = props.image.height || 3;
  return Math.min(2, Math.max(0.6, w / h));
});
</script>

<template>
  <div class="card-wrap" :class="{ selected }">
    <div class="thumb" :style="{ paddingTop: `${(1 / ratio) * 100}%` }">
      <img :src="image.thumbUrl" :alt="image.name" loading="lazy" />
      <div class="mask">
        <div class="mask-actions">
          <el-tooltip :content="`复制${copyFormatLabel(format)}`" placement="top">
            <el-button circle size="small" :icon="CopyDocument" @click.stop="copy" />
          </el-tooltip>
          <el-tooltip content="查看详情" placement="top">
            <el-button circle size="small" :icon="View" @click.stop="emit('open', image)" />
          </el-tooltip>
          <el-tooltip content="删除" placement="top">
            <el-button circle size="small" type="danger" :icon="Delete" @click.stop="emit('delete', image)" />
          </el-tooltip>
        </div>
      </div>
      <div v-if="!image.publicVisible" class="badge">
        <el-icon :size="12"><Lock /></el-icon> 私有
      </div>
      <div v-if="selectable" class="picker" @click.stop="emit('select', image)">
        <el-checkbox :model-value="selected" />
      </div>
    </div>
    <div class="meta" @click="emit('open', image)">
      <div class="name" :title="image.name">{{ image.name }}</div>
      <div class="sub muted">
        <span>{{ formatBytes(image.sizeBytes) }}</span>
        <span v-if="image.width">· {{ image.width }}×{{ image.height }}</span>
        <span v-if="showOwner">· {{ image.ownerName }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.card-wrap {
  position: relative;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 12px;
  overflow: hidden;
  transition: box-shadow 0.18s, transform 0.18s, border-color 0.18s;
}

.card-wrap:hover {
  box-shadow: var(--shadow-md);
  transform: translateY(-2px);
}

.card-wrap.selected {
  border-color: var(--primary);
  box-shadow: 0 0 0 2px rgba(59, 110, 245, 0.18);
}

.thumb {
  position: relative;
  width: 100%;
  background: #f3f5f9;
  overflow: hidden;
}

.thumb img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.mask {
  position: absolute;
  inset: 0;
  background: linear-gradient(to top, rgba(12, 18, 34, 0.55), rgba(12, 18, 34, 0.05) 60%, transparent);
  opacity: 0;
  transition: opacity 0.18s;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  padding-bottom: 10px;
}

.card-wrap:hover .mask {
  opacity: 1;
}

.mask-actions {
  display: flex;
  gap: 6px;
}

.badge {
  position: absolute;
  top: 8px;
  left: 8px;
  background: rgba(17, 24, 39, 0.75);
  color: #fff;
  font-size: 11px;
  padding: 2px 7px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.picker {
  position: absolute;
  top: 6px;
  right: 6px;
  background: rgba(255, 255, 255, 0.92);
  border-radius: 8px;
  padding: 2px 4px;
}

.meta {
  padding: 9px 11px 10px;
  cursor: pointer;
}

.name {
  font-size: 13px;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sub {
  font-size: 11px;
  margin-top: 3px;
  display: flex;
  gap: 4px;
  flex-wrap: wrap;
}
</style>
