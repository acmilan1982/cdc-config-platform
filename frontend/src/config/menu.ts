export interface MenuItem {
  path: string
  title: string
  icon: string
  /** 为 true 时点击菜单以新标签页打开（如独立大屏），不在当前管理页内导航。 */
  newTab?: boolean
}

export interface MenuGroup {
  title: string
  items: MenuItem[]
}

export const menuGroups: MenuGroup[] = [
  {
    title: '配置管理',
    items: [
      { path: '/config/data-source', title: '数据源管理', icon: 'DataAnalysis' },
      { path: '/config/client', title: '探针端管理', icon: 'Monitor' },
      { path: '/config/subscribe', title: '数据订阅', icon: 'Connection' },
      { path: '/config/server', title: '中心端配置', icon: 'Setting' }
    ]
  },
  {
    title: '运行监控',
    items: [
      { path: '/monitor/cdc-node', title: 'CDC 节点状态', icon: 'Odometer' },
      { path: '/monitor/data-source-state', title: '源库快照状态', icon: 'DataLine' },
      { path: '/monitor/topic-offset', title: '数据同步进度', icon: 'TrendCharts' },
      { path: '/monitor/log-query', title: '日志查询', icon: 'Document' },
      { path: '/monitor/job-failure/history', title: '故障历史', icon: 'Document' },
      { path: '/monitor/job-failure', title: '故障监控', icon: 'WarningFilled' },
      { path: '/large-screen', title: '数据同步统计大屏', icon: 'DataBoard', newTab: true }
    ]
  }
]
