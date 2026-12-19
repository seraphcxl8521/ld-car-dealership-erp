import type { Directive } from 'vue'

function markScrollableBody(root: HTMLElement) {
  const body = root.querySelector<HTMLElement>('.el-descriptions__body')
  if (!body) return
  body.tabIndex = 0
  body.setAttribute('role', 'region')
  body.setAttribute('aria-label', '详细信息')
}

export const focusableScroll: Directive<HTMLElement> = {
  mounted(root) {
    markScrollableBody(root)
  },
  updated(root) {
    markScrollableBody(root)
  },
}
