<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../../api/client'
import { useSessionStore } from '../../stores/session'

interface DepartmentNode {
  id: string | number
  storeId: string | number
  parentId: string | number
  deptCode: string
  deptName: string
  status: string
  children?: DepartmentNode[]
}

interface HrEmployee {
  id: string | number
  storeId: string | number
  departmentId: string | number
  userId?: string | number
  employeeNo: string
  employeeName: string
  mobileMasked?: string
  jobTitle?: string
  employmentStatus: string
  hireDate?: string
  resignDate?: string
}

interface StoreOption {
  id: number
  storeName: string
}

interface UserOption {
  id: number
  username: string
  realName: string
  primaryStoreId?: number
}

const session = useSessionStore()
const roles = computed(() => new Set(session.user?.roles ?? []))
const canManageOrg = computed(() => ['GROUP_ADMIN', 'HR_ADMIN', 'STORE_HR'].some((role) => roles.value.has(role)))
const canGroupManage = computed(() => ['GROUP_ADMIN', 'HR_ADMIN'].some((role) => roles.value.has(role)))

const tree = ref<DepartmentNode[]>([])
const departments = ref<DepartmentNode[]>([])
const employees = ref<HrEmployee[]>([])
const stores = ref<StoreOption[]>([])
const users = ref<UserOption[]>([])
const loading = ref(false)
const selectedDepartmentId = ref<string | undefined>()

const deptDialog = ref(false)
const deptForm = reactive({
  id: '',
  storeId: '0',
  parentId: '0',
  deptCode: '',
  deptName: '',
  sortOrder: 0,
  status: 'ACTIVE',
})

const employeeDialog = ref(false)
const employeeForm = reactive({
  id: '',
  departmentId: '',
  userId: '',
  employeeNo: '',
  employeeName: '',
  mobile: '',
  jobTitle: '',
  employmentStatus: 'ACTIVE',
  hireDate: '',
})

const transferDialog = ref(false)
const transferForm = reactive({ employeeId: '', departmentId: '', reason: '' })
const bindDialog = ref(false)
const bindForm = reactive({ employeeId: '', userId: '', roleCode: 'SALES_CONSULTANT' })

async function load() {
  loading.value = true
  try {
    const [treeData, flat, storeList, userList] = await Promise.all([
      api<DepartmentNode[]>('/api/hr/departments/tree'),
      api<DepartmentNode[]>('/api/hr/departments'),
      api<StoreOption[]>('/api/hr/stores'),
      api<UserOption[]>('/api/hr/users'),
    ])
    tree.value = treeData
    departments.value = flat
    stores.value = storeList
    users.value = userList
    await loadEmployees()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载人力组织失败')
  } finally {
    loading.value = false
  }
}

async function loadEmployees() {
  employees.value = await api<HrEmployee[]>(
    selectedDepartmentId.value
      ? `/api/hr/employees?departmentId=${selectedDepartmentId.value}`
      : '/api/hr/employees',
  )
}

async function selectDepartment(node: DepartmentNode) {
  selectedDepartmentId.value = String(node.id)
  await loadEmployees()
}

function openDeptDialog(node?: DepartmentNode, parent?: DepartmentNode) {
  deptForm.id = node ? String(node.id) : ''
  deptForm.storeId = String(node?.storeId ?? parent?.storeId ?? 0)
  deptForm.parentId = String(node?.parentId ?? parent?.id ?? 0)
  deptForm.deptCode = node?.deptCode ?? ''
  deptForm.deptName = node?.deptName ?? ''
  deptForm.sortOrder = 0
  deptForm.status = node?.status ?? 'ACTIVE'
  deptDialog.value = true
}

async function saveDepartment() {
  try {
    const payload = {
      storeId: Number(deptForm.storeId),
      parentId: Number(deptForm.parentId),
      deptCode: deptForm.deptCode,
      deptName: deptForm.deptName,
      sortOrder: deptForm.sortOrder,
      status: deptForm.status,
    }
    await api(deptForm.id ? `/api/hr/departments/${deptForm.id}` : '/api/hr/departments', {
      method: deptForm.id ? 'PUT' : 'POST',
      body: JSON.stringify(payload),
    })
    ElMessage.success('部门已保存')
    deptDialog.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存部门失败')
  }
}

async function removeDepartment(node: DepartmentNode) {
  try {
    await ElMessageBox.confirm(`确认删除部门「${node.deptName}」？`, '删除确认', { type: 'warning' })
    await api(`/api/hr/departments/${node.id}`, { method: 'DELETE' })
    ElMessage.success('部门已删除')
    await load()
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error instanceof Error ? error.message : '删除部门失败')
    }
  }
}

function openEmployeeDialog(employee?: HrEmployee) {
  employeeForm.id = employee ? String(employee.id) : ''
  employeeForm.departmentId = employee ? String(employee.departmentId) : String(selectedDepartmentId.value ?? '')
  employeeForm.userId = employee?.userId ? String(employee.userId) : ''
  employeeForm.employeeNo = employee?.employeeNo ?? ''
  employeeForm.employeeName = employee?.employeeName ?? ''
  employeeForm.mobile = ''
  employeeForm.jobTitle = employee?.jobTitle ?? ''
  employeeForm.employmentStatus = employee?.employmentStatus ?? 'ACTIVE'
  employeeForm.hireDate = employee?.hireDate ?? ''
  employeeDialog.value = true
}

async function saveEmployee() {
  try {
    const payload = {
      departmentId: Number(employeeForm.departmentId),
      userId: employeeForm.userId ? Number(employeeForm.userId) : null,
      employeeNo: employeeForm.employeeNo,
      employeeName: employeeForm.employeeName,
      mobile: employeeForm.mobile || undefined,
      jobTitle: employeeForm.jobTitle,
      employmentStatus: employeeForm.employmentStatus,
      hireDate: employeeForm.hireDate || undefined,
    }
    await api(employeeForm.id ? `/api/hr/employees/${employeeForm.id}` : '/api/hr/employees', {
      method: employeeForm.id ? 'PUT' : 'POST',
      body: JSON.stringify(payload),
    })
    ElMessage.success('员工档案已保存')
    employeeDialog.value = false
    await loadEmployees()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存员工失败')
  }
}

function openTransfer(employee: HrEmployee) {
  transferForm.employeeId = String(employee.id)
  transferForm.departmentId = String(employee.departmentId)
  transferForm.reason = ''
  transferDialog.value = true
}

async function saveTransfer() {
  try {
    await api(`/api/hr/employees/${transferForm.employeeId}/transfer`, {
      method: 'POST',
      body: JSON.stringify({
        departmentId: Number(transferForm.departmentId),
        reason: transferForm.reason,
      }),
    })
    ElMessage.success('调岗/调店已完成，历史快照保持不变')
    transferDialog.value = false
    await loadEmployees()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '调岗失败')
  }
}

function openBind(employee: HrEmployee) {
  bindForm.employeeId = String(employee.id)
  bindForm.userId = employee.userId ? String(employee.userId) : ''
  bindForm.roleCode = 'SALES_CONSULTANT'
  bindDialog.value = true
}

async function saveBind() {
  try {
    await api(`/api/hr/employees/${bindForm.employeeId}/bind-account`, {
      method: 'POST',
      body: JSON.stringify({ userId: Number(bindForm.userId), roleCode: bindForm.roleCode }),
    })
    ElMessage.success('账号已绑定')
    bindDialog.value = false
    await loadEmployees()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '绑定账号失败')
  }
}

async function resign(employee: HrEmployee) {
  try {
    await ElMessageBox.confirm(
      `确认将 ${employee.employeeName} 置为离职？关联账号会立即被踢下线。`,
      '离职确认',
      { type: 'warning' },
    )
    await api(`/api/hr/employees/${employee.id}/resign`, { method: 'POST' })
    ElMessage.success('员工已离职，关联账号已踢下线')
    await loadEmployees()
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error instanceof Error ? error.message : '离职操作失败')
    }
  }
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>部门与员工管理</h2>
        <p>维护集团/门店部门树、员工档案、调岗调店及系统账号绑定；离职自动联动 IAM 踢下线。</p>
      </div>
      <div class="head-actions">
        <el-button v-if="canManageOrg" type="primary" @click="openDeptDialog()">新建部门</el-button>
        <el-button v-if="canManageOrg" @click="openEmployeeDialog()">员工建档</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="hr-grid">
      <el-card v-loading="loading" class="tree-card">
        <template #header>部门树</template>
        <el-tree
          :data="tree"
          node-key="id"
          default-expand-all
          :props="{ label: 'deptName', children: 'children' }"
          highlight-current
          @node-click="selectDepartment"
        >
          <template #default="{ data }">
            <div class="tree-node">
              <span>{{ data.deptName }}</span>
              <el-tag size="small" type="info">{{ data.storeId === '0' || data.storeId === 0 ? '集团' : `门店 ${data.storeId}` }}</el-tag>
              <span v-if="canManageOrg" class="tree-actions">
                <el-button link size="small" @click.stop="openDeptDialog(data)">编辑</el-button>
                <el-button link size="small" type="danger" @click.stop="removeDepartment(data)">删除</el-button>
              </span>
            </div>
          </template>
        </el-tree>
      </el-card>

      <el-card class="table-card">
        <template #header>
          <div class="card-head">
            <span>员工列表</span>
            <el-select
              v-model="selectedDepartmentId"
              clearable
              placeholder="全部部门"
              size="small"
              style="width: 220px"
              @change="loadEmployees"
            >
              <el-option
                v-for="dept in departments"
                :key="String(dept.id)"
                :label="dept.deptName"
                :value="String(dept.id)"
              />
            </el-select>
          </div>
        </template>
        <el-table :data="employees" size="small" empty-text="暂无员工">
          <el-table-column prop="employeeNo" label="工号" width="120" />
          <el-table-column prop="employeeName" label="姓名" width="110" />
          <el-table-column prop="jobTitle" label="岗位" min-width="130" />
          <el-table-column prop="mobileMasked" label="手机号（脱敏）" width="140" />
          <el-table-column label="部门" min-width="130">
            <template #default="{ row }">
              {{ departments.find((dept) => String(dept.id) === String(row.departmentId))?.deptName ?? row.departmentId }}
            </template>
          </el-table-column>
          <el-table-column label="账号" width="100">
            <template #default="{ row }">
              {{ row.userId ? `UID ${row.userId}` : '无账号' }}
            </template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="row.employmentStatus === 'RESIGNED' ? 'danger' : row.employmentStatus === 'PROBATION' ? 'warning' : 'success'">
                {{ row.employmentStatus }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column v-if="canManageOrg" label="操作" width="230">
            <template #default="{ row }">
              <el-button link type="primary" @click="openEmployeeDialog(row)">编辑</el-button>
              <el-button link @click="openTransfer(row)">调岗</el-button>
              <el-button v-if="!row.userId" link @click="openBind(row)">绑定账号</el-button>
              <el-button
                v-if="row.employmentStatus !== 'RESIGNED'"
                link
                type="danger"
                @click="resign(row)"
              >
                离职
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </div>

    <el-dialog v-model="deptDialog" :title="deptForm.id ? '编辑部门' : '新建部门'" width="520px">
      <el-form label-width="100px">
        <el-form-item label="归属门店">
          <el-select v-model="deptForm.storeId" style="width: 100%" :disabled="!canGroupManage">
            <el-option label="集团直属（0）" value="0" />
            <el-option v-for="store in stores" :key="store.id" :label="store.storeName" :value="String(store.id)" />
          </el-select>
        </el-form-item>
        <el-form-item label="上级部门">
          <el-select v-model="deptForm.parentId" style="width: 100%">
            <el-option label="顶级部门（0）" value="0" />
            <el-option
              v-for="dept in departments"
              :key="String(dept.id)"
              :label="dept.deptName"
              :value="String(dept.id)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="部门编码">
          <el-input v-model="deptForm.deptCode" :disabled="Boolean(deptForm.id)" />
        </el-form-item>
        <el-form-item label="部门名称">
          <el-input v-model="deptForm.deptName" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="deptForm.status" style="width: 160px">
            <el-option label="启用" value="ACTIVE" />
            <el-option label="停用" value="INACTIVE" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deptDialog = false">取消</el-button>
        <el-button type="primary" @click="saveDepartment">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="employeeDialog" :title="employeeForm.id ? '编辑员工' : '员工建档'" width="560px">
      <el-form label-width="100px">
        <el-form-item label="主部门">
          <el-select v-model="employeeForm.departmentId" style="width: 100%">
            <el-option
              v-for="dept in departments"
              :key="String(dept.id)"
              :label="`${dept.deptName}（${dept.storeId === '0' || dept.storeId === 0 ? '集团' : `门店 ${dept.storeId}`}）`"
              :value="String(dept.id)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="工号">
          <el-input v-model="employeeForm.employeeNo" :disabled="Boolean(employeeForm.id)" />
        </el-form-item>
        <el-form-item label="姓名">
          <el-input v-model="employeeForm.employeeName" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="employeeForm.mobile" placeholder="留空表示不更新" />
        </el-form-item>
        <el-form-item label="岗位">
          <el-input v-model="employeeForm.jobTitle" />
        </el-form-item>
        <el-form-item label="入职日期">
          <el-input v-model="employeeForm.hireDate" placeholder="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item label="关联账号">
          <el-select v-model="employeeForm.userId" clearable style="width: 100%">
            <el-option
              v-for="user in users"
              :key="user.id"
              :label="`${user.realName}（${user.username}）`"
              :value="String(user.id)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="在职状态">
          <el-select v-model="employeeForm.employmentStatus" style="width: 180px">
            <el-option label="在职" value="ACTIVE" />
            <el-option label="试用" value="PROBATION" />
            <el-option label="离职" value="RESIGNED" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="employeeDialog = false">取消</el-button>
        <el-button type="primary" @click="saveEmployee">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="transferDialog" title="调岗 / 调店" width="460px">
      <el-form label-width="100px">
        <el-form-item label="目标部门">
          <el-select v-model="transferForm.departmentId" style="width: 100%">
            <el-option
              v-for="dept in departments"
              :key="String(dept.id)"
              :label="dept.deptName"
              :value="String(dept.id)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="调动原因">
          <el-input v-model="transferForm.reason" type="textarea" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="transferDialog = false">取消</el-button>
        <el-button type="primary" @click="saveTransfer">确认调动</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="bindDialog" title="绑定系统账号" width="460px">
      <el-form label-width="100px">
        <el-form-item label="系统账号">
          <el-select v-model="bindForm.userId" style="width: 100%">
            <el-option
              v-for="user in users"
              :key="user.id"
              :label="`${user.realName}（${user.username}）`"
              :value="String(user.id)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="默认角色">
          <el-select v-model="bindForm.roleCode" style="width: 100%">
            <el-option label="销售顾问（SALES_CONSULTANT）" value="SALES_CONSULTANT" />
            <el-option label="服务顾问（SERVICE_ADVISOR）" value="SERVICE_ADVISOR" />
            <el-option label="门店人事（STORE_HR）" value="STORE_HR" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="bindDialog = false">取消</el-button>
        <el-button type="primary" @click="saveBind">确认绑定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-head { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--space-3); flex-wrap: wrap; margin-bottom: 18px; }
.page-head h2 { margin: 0 0 4px; font-size: var(--font-size-xl); }
.page-head p { margin: 0; color: var(--color-text-secondary); font-size: var(--font-size-sm); }
.head-actions { display: flex; gap: var(--space-2); flex-wrap: wrap; }
.hr-grid { display: grid; grid-template-columns: 360px minmax(0, 1fr); gap: var(--space-4); }
.tree-node { display: flex; align-items: center; gap: 6px; flex: 1; min-width: 0; }
.tree-actions { margin-left: auto; }
.card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
@media (max-width: 1100px) { .hr-grid { grid-template-columns: 1fr; } }
</style>
