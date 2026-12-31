import { describe, it, expect, afterEach } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import PageErrorState from './PageErrorState.vue'

const wrappers: VueWrapper[] = []

function mountState(props: Record<string, unknown> = {}): VueWrapper {
  const wrapper = mount(PageErrorState, {
    props: {
      title: '加载失败',
      description: '页面请求失败，请稍后重新加载。',
      ...props
    },
    global: { plugins: [ElementPlus] }
  })
  wrappers.push(wrapper)
  return wrapper
}

afterEach(() => {
  while (wrappers.length > 0) {
    wrappers.pop()?.unmount()
  }
})

describe('PageErrorState 公共错误页', () => {
  it('居中展示图标、标题、说明及默认“重新加载”主按钮', () => {
    const wrapper = mountState()
    expect(wrapper.find('.page-error-icon').exists()).toBe(true)
    expect(wrapper.find('.page-error-title').text()).toBe('加载失败')
    expect(wrapper.find('.page-error-description').text()).toBe('页面请求失败，请稍后重新加载。')
    expect(wrapper.find('.page-error-suggestion').exists()).toBe(false)
    const button = wrapper.find('.page-error-retry')
    expect(button.text()).toBe('重新加载')
    expect(button.classes()).toContain('app-primary-button')
    expect((button.element as HTMLButtonElement).disabled).toBe(false)
  })

  it('支持页面自定义建议与按钮文案，仅发出 retry 事件', async () => {
    const wrapper = mountState({
      title: '配置数据加载失败',
      description: '无法读取监控配置数据。',
      suggestion: '请稍后重新加载。',
      buttonText: '重试'
    })
    expect(wrapper.find('.page-error-suggestion').text()).toBe('请稍后重新加载。')
    const button = wrapper.find('.page-error-retry')
    expect(button.text()).toBe('重试')

    await button.trigger('click')
    expect(wrapper.emitted('retry')).toHaveLength(1)

    await button.trigger('click')
    expect(wrapper.emitted('retry')).toHaveLength(2)
  })

  it('loading 时按钮禁用、显示加载态且不触发 retry，组件本身不发请求或管理计时器', async () => {
    const wrapper = mountState({ loading: true })
    const button = wrapper.find('.page-error-retry')
    expect((button.element as HTMLButtonElement).disabled).toBe(true)
    expect(button.classes()).toContain('is-loading')
    await button.trigger('click')
    expect(wrapper.emitted('retry')).toBeUndefined()
  })
})
