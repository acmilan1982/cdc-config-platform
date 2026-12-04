# CDC配置管理平台 - 后端服务

## 技术栈

- JDK 8
- Spring Boot 2.7.18
- Maven
- MyBatis-Plus 3.5.3.1
- Oracle 19c (ojdbc8)
- SpringDoc OpenAPI 1.7.0
- Bean Validation

## 构建命令

```bash
cd backend

# 编译（跳过测试）
mvn clean compile -DskipTests

# 运行测试
mvn clean test

# 打包
mvn clean package
```

## 启动命令

```bash
# 方式一：Maven 插件启动
mvn spring-boot:run

# 方式二：JAR 包启动
java -jar target/cdc-config-platform-backend-1.0.0-SNAPSHOT.jar
```

## 配置文件

| 文件 | 说明 |
|------|------|
| `src/main/resources/application.yml` | 主配置（端口、MyBatis-Plus、SpringDoc） |
| `src/main/resources/application-dev.yml` | 开发环境配置（Oracle 数据源、日志级别） |

默认激活 `dev` profile。

## 接口地址

| 接口 | 地址 |
|------|------|
| 健康检查 | http://localhost:8080/api/health |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |

## 接口地址

| 接口 | 地址 |
|------|------|
| 健康检查 | http://localhost:8080/api/health |
| 数据源列表查询 | GET /api/data-sources |
| 数据源详情 | GET /api/data-sources/{dataSourceId} |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |

## 数据源管理 API

数据源列表支持按 ID、名称或主机模糊查询，返回匹配记录数组。新增、编辑、删除、启停、连接测试、业务属性及命名策略的接口见[数据源管理 API 基线](../docs/features/data-source-management/API.md)。

### 只读查询示例

```bash
curl 'http://localhost:8080/api/data-sources?id=DS001'
```

实际调用写入开发库的接口前，须按项目规定取得负责人授权。

## 当前状态

已实现：

- 统一响应结构（ApiResponse）
- 统一分页结构（PageResult）
- 全局异常处理
- 参数校验（Bean Validation）
- Swagger/OpenAPI 文档
- 健康检查接口
- CORS 开发环境跨域配置
- Oracle 数据源连接
- 数据源管理 CRUD、启停、业务属性及源库到目标库的命名策略
- ZooKeeper 客户端监控只读 API

## ZooKeeper 客户端监控 API

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/api/monitor/zookeeper/clients` | 查询全部 CDC 客户端节点（聚合 clients/status/ip/jobs/scn） |
| GET | `/api/monitor/zookeeper/health` | ZooKeeper 连接健康检查 |

详见 [节点监控接口](../docs/features/zk-node-monitor/API.md)。

### 环境变量

| 变量 | 默认值 | 说明 |
|------|--------|------|
| CDC_ZK_CONNECT | 192.168.174.51:2181 | ZooKeeper 连接地址 |
| CDC_ZK_ROOT | /bsoft-cdc | ZooKeeper 根路径 |

### 只读安全边界

本模块仅使用 Curator 的 `checkExists`、`getChildren`、`getData` 操作。项目业务代码不调用任何 ZooKeeper 写 API（create、setData、delete、setACL 等）。

### 真实 ZooKeeper 只读验证

```bash
# 查询所有客户端
curl http://localhost:8080/api/monitor/zookeeper/clients

# ZK 连接健康
curl http://localhost:8080/api/monitor/zookeeper/health
```
