<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { UploadFilled, Search, Delete, Check } from '@element-plus/icons-vue';
import ImageCard from '@/components/ImageCard.vue';
import ImageDetailDrawer from '@/components/ImageDetailDrawer.vue';
import { api, type Album, type ImageItem } from '@/api';
import { debounce } from '@/utils';

const router = useRouter();

const items = ref<ImageItem[]>([]);
const albums = ref<Album[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(24);
const keyword = ref('');
const albumId = ref<number | null>(null);
const loading = ref(false);

const selectionMode = ref(false);
const selected = ref(new Set<number>());
const detail = ref<ImageItem | null>(null);

const hasSelection = computed(() => selected.value.size > 0);

async function load() {
  loading.value = true;
  try {
    const res = await api.images({
      page: page.value,
      size: size.value,
      keyword: keyword.value.trim() || undefined,
      albumId: albumId.value ?? undefined,
    });
    items.value = res.items;
    total.value = res.total;
  } finally {
    loading.value = false;
  }
}

const reload = debounce(() => {
  page.value = 1;
  load();
}, 320);

watch(keyword, reload);
watch(albumId, () => {
  page.value = 1;
  load();
});
watch(page, load);

function toggleSelect(img: ImageItem) {
  const next = new Set(selected.value);
  next.has(img.id) ? next.delete(img.id) : next.add(img.id);
  selected.value = next;
}

function toggleMode() {
  selectionMode.value = !selectionMode.value;
  selected.value = new Set();
}

function onUpdated(updated: ImageItem) {
  const idx = items.value.findIndex((i) => i.id === updated.id);
  if (idx >= 0) items.value[idx] = { ...items.value[idx], ...updated };
  detail.value = updated;
}

async function removeOne(img: ImageItem) {
  await ElMessageBox.confirm(`确定删除「${img.name}」？链接将立即失效。`, '删除图片', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  });
  await api.deleteImage(img.id);
  ElMessage.success('已删除');
  items.value = items.value.filter((i) => i.id !== img.id);
  total.value = Math.max(0, total.value - 1);
  if (detail.value?.id === img.id) detail.value = null;
}

async function removeSelected() {
  if (!hasSelection.value) return;
  const ids = [...selected.value];
  await ElMessageBox.confirm(`确定删除选中的 ${ids.length} 张图片？`, '批量删除', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  });
  await api.batchDelete(ids);
  ElMessage.success(`已删除 ${ids.length} 张`);
  selected.value = new Set();
  selectionMode.value = false;
  load();
}

onMounted(async () => {
  await load();
  albums.value = await api.albums().catch(() => []);
});
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">我的图库</h1>
        <div class="page-sub">共 {{ total }} 张图片</div>
      </div>
      <div class="tools">
        <el-input
          v-model="keyword"
          placeholder="搜索文件名"
          :prefix-icon="Search"
          clearable
          style="width: 200px"
        />
        <el-select v-model="albumId" placeholder="全部相册" clearable style="width: 150px">
          <el-option v-for="a in albums" :key="a.id" :label="a.name" :value="a.id" />
        </el-select>
        <el-button :type="selectionMode ? 'primary' : 'default'" :icon="Check" @click="toggleMode">
          {{ selectionMode ? '退出选择' : '选择' }}
        </el-button>
        <el-button type="primary" :icon="UploadFilled" @click="router.push('/upload')">上传</el-button>
      </div>
    </div>

    <div v-if="selectionMode" class="batchbar card">
      <span>已选 {{ selected.size }} 张</span>
      <div class="batch-actions">
        <el-button size="small" @click="selected = new Set(items.map((i) => i.id))">全选本页</el-button>
        <el-button size="small" @click="selected = new Set()">清空</el-button>
        <el-button size="small" type="danger" :icon="Delete" :disabled="!hasSelection" @click="removeSelected">
          删除选中
        </el-button>
      </div>
    </div>

    <div v-loading="loading" class="gallery">
      <div v-if="!loading && items.length === 0" class="empty card">
        <div style="font-size: 15px; margin-bottom: 10px">还没有图片</div>
        <el-button type="primary" :icon="UploadFilled" @click="router.push('/upload')">上传第一张</el-button>
      </div>

      <div v-else class="grid">
        <ImageCard
          v-for="img in items"
          :key="img.id"
          :image="img"
          :selectable="selectionMode"
          :selected="selected.has(img.id)"
          @open="detail = $event"
          @delete="removeOne"
          @select="toggleSelect"
        />
      </div>
    </div>

    <div v-if="total > size" class="pager">
      <el-pagination
        v-model:current-page="page"
        :page-size="size"
        :total="total"
        layout="prev, pager, next"
        background
      />
    </div>

    <ImageDetailDrawer
      :image="detail"
      :albums="albums"
      @close="detail = null"
      @updated="onUpdated"
      @deleted="(id) => { items = items.filter((i) => i.id !== id); total--; detail = null; }"
    />
  </div>
</template>

<style scoped>
.tools {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}

.batchbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  margin-bottom: 14px;
  font-size: 13px;
}

.batch-actions {
  display: flex;
  gap: 8px;
}

.gallery {
  min-height: 200px;
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 14px;
}

.pager {
  display: flex;
  justify-content: center;
  margin-top: 24px;
}
</style>
