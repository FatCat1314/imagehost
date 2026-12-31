<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Search } from '@element-plus/icons-vue';
import ImageCard from '@/components/ImageCard.vue';
import ImageDetailDrawer from '@/components/ImageDetailDrawer.vue';
import { api, type ImageItem } from '@/api';
import { debounce } from '@/utils';

const items = ref<ImageItem[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(24);
const keyword = ref('');
const ownerId = ref<number | undefined>();
const loading = ref(false);
const detail = ref<ImageItem | null>(null);

async function load() {
  loading.value = true;
  try {
    const res = await api.adminImages({
      page: page.value,
      size: size.value,
      keyword: keyword.value.trim() || undefined,
      ownerId: ownerId.value,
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
watch(page, load);

async function remove(img: ImageItem) {
  await ElMessageBox.confirm(`删除「${img.name}」（属于 ${img.ownerName || img.ownerId}）？`, '删除图片', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  });
  await api.deleteImage(img.id);
  ElMessage.success('已删除');
  items.value = items.value.filter((i) => i.id !== img.id);
  total.value--;
  detail.value = null;
}

async function filterOwner() {
  if (!ownerId.value) return;
  page.value = 1;
  await load();
  ElMessage.info(`已筛选用户 #${ownerId.value}`);
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">全站图片</h1>
        <div class="page-sub">共 {{ total }} 张 · 管理员可查看并删除任意用户的图片</div>
      </div>
      <div class="tools">
        <el-input
          v-model="keyword"
          placeholder="搜索文件名"
          :prefix-icon="Search"
          clearable
          style="width: 200px"
        />
        <el-input
          v-model.number="ownerId"
          placeholder="用户 ID"
          style="width: 130px"
          clearable
          @keyup.enter="filterOwner"
          @clear="load"
        />
        <el-button @click="filterOwner">筛选</el-button>
      </div>
    </div>

    <div v-loading="loading" style="min-height: 200px">
      <div v-if="!loading && items.length === 0" class="empty card">没有图片</div>
      <div v-else class="grid">
        <ImageCard
          v-for="img in items"
          :key="img.id"
          :image="img"
          show-owner
          @open="detail = $event"
          @delete="remove"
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
      show-upload-meta
      @close="detail = null"
      @updated="detail = $event"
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
