<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useRoute } from 'vue-router'
import { useSessionStore } from '../stores/session'

const session = useSessionStore()
const router = useRouter()
const route = useRoute()

const storeOptions = computed(() =>
  (session.user?.allowedStores ?? []).map((id) => ({
    value: id,
    label: id === session.user?.storeId ? `${session.user?.storeName}（当前）` : `门店 ${id}`,
  })),
)

let lastStoreId = session.user?.storeId ?? ''
watch(
  () => session.user?.storeId,
  async (storeId) => {
    if (!storeId || storeId === lastStoreId) return
    lastStoreId = storeId
    await router.replace({
      path: route.path,
      query: { ...route.query, store: storeId },
    })
  },
)

async function changeStore(storeId: string) {
  await session.switchStore(storeId)
}

function logout() {
  session.logout()
  router.push('/login')
}
</script>

<template>
  <el-container class="layout">
    <el-aside width="210px" class="aside">
      <div class="brand">LD Car Dealer</div>
      <el-menu :default-active="$route.path" router background-color="#14243b" text-color="#d7e3f4">
        <el-menu-item index="/dashboard">工作台</el-menu-item>
        <el-menu-item index="/vehicles">整车库存</el-menu-item>
        <el-menu-item index="/purchases">采购入库</el-menu-item>
        <el-menu-item index="/sales-orders">销售订单</el-menu-item>
        <el-menu-item index="/finance/cashier">出纳复核</el-menu-item>
        <el-menu-item index="/aftersales/work-orders">售后工单</el-menu-item>
        <el-menu-item index="/aftersales/parts">配件库存</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <div class="context">
          <el-tag type="info">{{ session.user?.userName }}</el-tag>
          <el-select
            :model-value="session.user?.storeId"
            size="small"
            class="store-select"
            @change="changeStore"
          >
            <el-option v-for="item in storeOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <span class="tenant">租户 {{ session.user?.tenantId }}</span>
        </div>
        <el-button link @click="logout">退出</el-button>
      </el-header>
      <el-main>
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.layout {
  min-height: 100vh;
}
.aside {
  background: #14243b;
}
.brand {
  color: white;
  font-weight: 600;
  padding: 22px 18px;
  letter-spacing: 0.02em;
}
.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid #e4e7ed;
  background: white;
}
.context {
  display: flex;
  align-items: center;
  gap: 10px;
}
.store-select {
  width: 210px;
}
.tenant {
  color: #909399;
  font-size: 12px;
}
</style>
