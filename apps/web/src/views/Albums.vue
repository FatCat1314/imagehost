<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, Edit, Delete, Picture } from '@element-plus/icons-vue';
import { api, type Album } from '@/api';

const router = useRouter();
const albums = ref<Album[]>([]);
const loading = ref(false);
const dialog = ref(false);
const editing = ref<Album | null>(null);
const saving = ref(false);
const form = reactive({ name: '', description: '' });

const title = computed(() => (editing.value ? '编辑相册' : '新建相册'));

async function load() {
  loading.value = true;
  try {
    albums.value = await api.albums();
  } finally {
    loading.value = false;
  }
}

function openCreate() {
  editing.value = null;
  form.name = '';
  form.description = '';
  dialog.value = true;
}

function openEdit(album: Album) {
  editing.value = album;
  form.name = album.name;
  form.description = album.description || '';
  dialog.value = true;
}

async function save() {
  if (!form.name.trim()) return ElMessage.warning('请输入相册名称');
  saving.value = true;
  try {
    if (editing.value) {
      await api.updateAlbum(editing.value.id, { name: form.name.trim(), description: form.description });
    } else {
      await api.createAlbum({ name: form.name.trim(), description: form.description });
    }
    ElMessage.success('已保存');
    dialog.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

async function remove(album: Album) {
  await ElMessageBox.confirm(`删除相册「${album.name}」？相册内图片会保留但变为未分组。`, '删除相册', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  });
  await api.deleteAlbum(album.id);
  ElMessage.success('已删除');
  await load();
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">相册</h1>
        <div class="page-sub">用相册对图片分组，删除相册不会删除图片</div>
      </div>
      <el-button type="primary" :icon="Plus" @click="openCreate">新建相册</el-button>
    </div>

    <div v-loading="loading">
      <div v-if="albums.length === 0 && !loading" class="empty card">
        <div style="margin-bottom: 10px">还没有相册</div>
        <el-button type="primary" :icon="Plus" @click="openCreate">创建第一个相册</el-button>
      </div>

      <div v-else class="grid-cards">
        <div v-for="album in albums" :key="album.id" class="album card">
          <div class="cover" @click="router.push({ path: '/gallery' })">
            <img v-if="album.coverUrl" :src="album.coverUrl" :alt="album.name" loading="lazy" />
            <div v-else class="cover-empty">
              <el-icon :size="26"><Picture /></el-icon>
            </div>
          </div>
          <div class="album-body">
            <div class="album-name">{{ album.name }}</div>
            <div class="album-sub muted">{{ album.imageCount }} 张图片</div>
            <div v-if="album.description" class="album-desc muted">{{ album.description }}</div>
          </div>
          <div class="album-actions">
            <el-button text size="small" :icon="Edit" @click="openEdit(album)">编辑</el-button>
            <el-button text size="small" type="danger" :icon="Delete" @click="remove(album)">删除</el-button>
          </div>
        </div>
      </div>
    </div>

    <el-dialog v-model="dialog" :title="title" width="420px">
      <el-form label-position="top">
        <el-form-item label="名称" required>
          <el-input v-model="form.name" maxlength="80" show-word-limit placeholder="例如：产品截图" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="form.description" type="textarea" :rows="3" maxlength="255" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.album {
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.cover {
  height: 130px;
  background: #f3f5f9;
  cursor: pointer;
  overflow: hidden;
}

.cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  transition: transform 0.25s;
}

.cover:hover img {
  transform: scale(1.04);
}

.cover-empty {
  height: 100%;
  display: grid;
  place-items: center;
  color: #b6c0d4;
}

.album-body {
  padding: 12px 14px 6px;
  flex: 1;
}

.album-name {
  font-weight: 600;
  font-size: 14px;
}

.album-sub {
  font-size: 12px;
  margin-top: 3px;
}

.album-desc {
  font-size: 12px;
  margin-top: 6px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.album-actions {
  padding: 4px 8px 8px;
  display: flex;
  justify-content: flex-end;
}
</style>
