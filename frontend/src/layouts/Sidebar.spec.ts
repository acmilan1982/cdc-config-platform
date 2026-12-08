import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createRouter, createMemoryHistory, type Router } from 'vue-router'
import { defineComponent, h } from 'vue'
import Sidebar from './Sidebar.vue'

/**
 * 侧栏入口（LARGE-SCREEN-DASHBOARD-UI-001）：
 * - 「数据同步统计大屏」用路由解析出的实际地址在新标签打开并启用 noopener；
 * - 其他菜单项仍在当前标签内切换路由；
 * - 点击大屏入口不改变当前管理页路由。
 */

const Stub = defineComponent({ name: 'Stub', setup: () => () => h('div', { class: 'stub' }) })

function makeRouter(): Router {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', redirect: '/config/data-source' },
      { path: '/config/data-source', name: 'DataSource', component: Stub, meta: { title: '数据源管理' } },
      { path: '/monitor/log-query', name: 'LogQuery', component: Stub, meta: { title: '日志查询' } },
      { path: '/large-screen', name: 'LargeScreen', component: Stub, meta: { title: '数据同步统计大屏', standalone: true } },
    ],
  })
}

async function mountSidebar(): Promise<{ wrapper: VueWrapper; router: Router }> {
  const router = makeRouter()
  await router.push('/config/data-source')
  await router.isReady()
  const wrapper = mount(Sidebar, { global: { plugins: [router, ElementPlus] } })
  await flushPromises()
  return { wrapper, router }
}

function menuItemByText(wrapper: VueWrapper, text: string) {
  const item = wrapper.findAll('.el-menu-item').find((n) => n.text().includes(text))
  expect(item, `应存在菜单项：${text}`).toBeTruthy()
  return item!
}

beforeEach(() => {
  vi.spyOn(window, 'open').mockImplementation(() => null)
})

afterEach(() => {
  vi.restoreAllMocks()
})

describe('Sidebar 数据同步统计大屏入口', () => {
  it('「运行监控」下提供大屏入口，点击以路由解析地址在新标签打开并启用 noopener，不改变当前路由', async () => {
    const { wrapper, router } = await mountSidebar()

    const item = menuItemByText(wrapper, '数据同步统计大屏')
    await item.trigger('click')
    await flushPromises()

    const openSpy = vi.mocked(window.open)
    const expected = router.resolve('/large-screen').href
    expect(openSpy).toHaveBeenCalledTimes(1)
    expect(openSpy).toHaveBeenCalledWith(expected, '_blank', 'noopener')
    // 当前管理页路由保持不变
    expect(router.currentRoute.value.path).toBe('/config/data-source')

    wrapper.unmount()
  })

  it('普通菜单项仍在当前标签内切换路由', async () => {
    const { wrapper, router } = await mountSidebar()

    await menuItemByText(wrapper, '日志查询').trigger('click')
    await flushPromises()

    expect(vi.mocked(window.open)).not.toHaveBeenCalled()
    expect(router.currentRoute.value.path).toBe('/monitor/log-query')

    wrapper.unmount()
  })
})
