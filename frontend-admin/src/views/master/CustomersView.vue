<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import type { Customer } from '../../api/types'
import { useSessionStore } from '../../stores/session'

const session = useSessionStore()
const customers = ref<Customer[]>([])
const loading = ref(false)
const creating = ref(false)
const revealId = ref<string | null>(null)
const revealed = ref<Record<string, { mobile: string; idCardNo?: string }>>({})
const showCreate = ref(false)
const form = reactive({ customerName: '', mobile: '', idCardNo: '' })

async function load() {
  loading.value = true
  try {
    customers.value = await api<Customer[]>('/api/master/customers')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载客户列表失败')
  } finally {
    loading.value = false
  }
}

async function reveal(customer: Customer) {
  revealId.value = customer.id
  try {
    const data = await api<Customer>(`/api/master/customers/${customer.id}/pii`)
    revealed.value[customer.id] = { mobile: data.mobile, idCardNo: data.idCardNo }
    ElMessage.success('已查看 PII 明文，操作已写入敏感读审计')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '无权查看客户明文')
  } finally {
    revealId.value = null
  }
}

async function createCustomer() {
  creating.value = true
  try {
    await api('/api/master/customers', {
      method: 'POST',
      body: JSON.stringify({
        customerName: form.customerName,
        mobile: form.mobile,
        idCardNo: form.idCardNo || null,
      }),
    })
    ElMessage.success('客户主档已创建')
    showCreate.value = false
    form.customerName = ''
    form.mobile = ''
    form.idCardNo = ''
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建客户失败')
  } finally {
    creating.value = false
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>客户主档与 PII 权限</h2>
        <p>列表默认脱敏展示；查看明文手机号/身份证号须具备权限并写入 SENSITIVE_READ 审计。</p>
      </div>
      <div class="head-actions">
        <el-button type="primary" @click="showCreate = true">新建客户</el-button>
        <el-button @click="load" :loading="loading">刷新</el-button>
      </div>
    </div>
    <el-table v-loading="loading" :data="customers" size="small" empty-text="暂无客户">
      <el-table-column prop="customerNo" label="客户编号" min-width="170" />
      <el-table-column prop="customerName" label="姓名" min-width="120" />
      <el-table-column label="手机号" min-width="150">
        <template #default="{ row }">
          {{ revealed[row.id]?.mobile ?? row.mobile }}
        </template>
      </el-table-column>
      <el-table-column label="身份证号" min-width="200">
        <template #default="{ row }">
          {{ revealed[row.id]?.idCardNo ?? row.idCardNo ?? '—' }}
        </template>
      </el-table-column>
      <el-table-column prop="customerType" label="类型" width="100" />
      <el-table-column label="操作" width="150">
        <template #default="{ row }">
          <el-button
            link
            type="primary"
            :loading="revealId === row.id"
            :disabled="!session.user"
            @click="reveal(row)"
          >
            查看明文
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="showCreate" title="新建客户主档" width="480px">
      <el-form label-width="100px">
        <el-form-item label="姓名"><el-input v-model="form.customerName" /></el-form-item>
        <el-form-item label="手机号"><el-input v-model="form.mobile" /></el-form-item>
        <el-form-item label="身份证号"><el-input v-model="form.idCardNo" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreate = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="createCustomer">保存客户</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
  margin-bottom: 18px;
}
h2,
.page-head h2 {
  margin: 0 0 4px;
  font-size: var(--font-size-xl);
  color: var(--color-text-primary);
}
.page-head p {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: var(--font-size-sm);
}
.head-actions {
  display: flex;
  gap: var(--space-2);
}
</style>
