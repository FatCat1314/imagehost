<template>
  <div class="nf">
    <h1>404</h1>
    <p class="muted">页面不存在</p>
    <el-button type="primary" @click="$router.push('/gallery')">返回图库</el-button>
  </div>
</template>

<style scoped>
.nf {
  min-height: 100vh;
  display: grid;
  place-content: center;
  justify-items: center;
  gap: 12px;
}

h1 {
  font-size: 72px;
  margin: 0;
  color: var(--primary);
  letter-spacing: -0.04em;
}
</style>
