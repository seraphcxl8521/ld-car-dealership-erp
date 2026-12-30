<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useSessionStore } from '../stores/session'
import { usePlatformSessionStore } from '../stores/platformSession'

const props = defineProps<{ channel: 'tenant' | 'platform' }>()
const open = defineModel<boolean>('open', { required: true })

const router = useRouter()
const session = useSessionStore()
const platformSession = usePlatformSessionStore()

const form = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const submitting = ref(false)

function resetForm() {
  form.oldPassword = ''
  form.newPassword = ''
  form.confirmPassword = ''
}

function validateNewPassword(value: string): boolean {
  if (value.length < 8 || value.length > 64) {
    ElMessage.warning('新密码长度须为 8~64 位')
    return false
  }
  if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) {
    ElMessage.warning('新密码必须同时包含字母和数字')
    return false
  }
  return true
}

async function handleOk() {
  if (!form.oldPassword || !form.newPassword) {
    ElMessage.warning('请填写原密码和新密码')
    return
  }
  if (!validateNewPassword(form.newPassword)) return
  if (form.newPassword !== form.confirmPassword) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  if (form.newPassword === form.oldPassword) {
    ElMessage.warning('新密码不能与原密码相同')
    return
  }
  submitting.value = true
  try {
    const params = { oldPassword: form.oldPassword, newPassword: form.newPassword }
    if (props.channel === 'platform') {
      await platformSession.changePassword(params)
    } else {
      await session.changePassword(params)
    }
    ElMessage.success('密码修改成功，请使用新密码重新登录')
    resetForm()
    open.value = false
    await router.replace(props.channel === 'platform' ? '/platform/login' : '/login')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '密码修改失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

function handleCancel() {
  resetForm()
  open.value = false
}
</script>

<template>
  <el-dialog
    v-model="open"
    title="修改密码"
    width="420px"
    append-to-body
    :close-on-click-modal="false"
    @closed="resetForm"
  >
    <el-form label-width="96px" @submit.prevent="handleOk">
      <el-form-item label="原密码">
        <el-input
          v-model="form.oldPassword"
          type="password"
          show-password
          autocomplete="current-password"
        />
      </el-form-item>
      <el-form-item label="新密码">
        <el-input
          v-model="form.newPassword"
          type="password"
          show-password
          autocomplete="new-password"
          placeholder="8~64 位，同时包含字母和数字"
        />
      </el-form-item>
      <el-form-item label="确认新密码">
        <el-input
          v-model="form.confirmPassword"
          type="password"
          show-password
          autocomplete="new-password"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="handleCancel">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="handleOk">确认修改</el-button>
    </template>
  </el-dialog>
</template>
