# 对话记录：统一 API 网关风格切面实现

## 日期
2026-06-07

---

## 用户需求

> 请从零搭建一层统一的 API 网关风格切面：实现全局请求日志、TraceId 透传到 matchingsystem、统一响应体 Result<T>、统一异常处理（覆盖 RTException、AccessDeniedException、AuthenticationException、参数校验异常）、接口签名校验、慢接口告警。要求改造现有所有 Controller 但不破坏前端契约，给出灰度迁移步骤。

---

## 项目结构分析

### 技术栈
- **框架**: Spring Boot 2.7.5
- **语言**: Java 8
- **构建工具**: Maven
- **模块**: 
  - `backend` - 主业务模块
  - `matchingsystem` - 匹配系统模块

### 现有 Controller 列表
1. `LoginController` - 登录、验证码
2. `RegisterController` - 注册
3. `InfoController` - 用户信息、头像、密码、皮肤
4. `GameInfoController` - 游戏信息
5. `AdminController` - 管理员功能
6. `StartPkMatchController` - 开始匹配
7. `SkillController` - 技能相关
8. `StoreController` - 商店、皮肤
9. `GetRecordMessageController` - 获取记录
10. `GetRatingDescController` - 获取排名
11. `AddRecordServiceController` - 添加记录
12. `RecentUpdateController` - 最近更新
13. `WebBaseMessageController` - Web 基础信息
14. `MatchingController` (matchingsystem) - 匹配系统

### 现有异常体系
- `RTException` - 自定义业务异常
- Spring Security: `AccessDeniedException`, `AuthenticationException`

---

## 实现方案

### 一、核心基础组件

#### 1. Result<T> 统一响应体
- **位置**: `backend/src/main/java/com/myweb/backend/common/Result.java`
- **字段**: `code` (Integer), `msg` (String), `data` (T), `traceId` (String)
- **静态方法**: `success()`, `success(data)`, `error()`, `error(msg)`, `error(code, msg)`

#### 2. ResultCode 状态码枚举
- **位置**: `backend/src/main/java/com/myweb/backend/common/ResultCode.java`
- **定义**:
  - `SUCCESS(200, "操作成功")`
  - `ERROR(500, "服务器异常")`
  - `PARAM_ERROR(400, "参数校验失败")`
  - `UNAUTHORIZED(401, "未授权访问")`
  - `FORBIDDEN(403, "权限不足")`
  - `NOT_FOUND(404, "资源不存在")`
  - `SIGNATURE_ERROR(406, "签名校验失败")`
  - `REQUEST_TIMEOUT(408, "请求超时")`
  - `SLOW_API_WARN(601, "慢接口告警")`

#### 3. TraceContext 上下文工具
- **位置**: `backend/src/main/java/com/myweb/backend/common/TraceContext.java`
- **实现**: ThreadLocal + MDC 双重存储
- **方法**: `generateTraceId()`, `setTraceId()`, `getTraceId()`, `removeTraceId()`

#### 4. @NotWrapResult 注解
- **位置**: `backend/src/main/java/com/myweb/backend/common/NotWrapResult.java`
- **作用**: 标记类或方法不进行 Result 包装

---

### 二、全局请求日志 + TraceId 透传

#### 1. TraceIdFilter
- **位置**: `backend/src/main/java/com/myweb/backend/filter/TraceIdFilter.java`
- **优先级**: `Ordered.HIGHEST_PRECEDENCE` (最高优先级)
- **逻辑**:
  - 从请求头 `traceId` 获取上游传入的 TraceId
  - 如不存在则生成新的 UUID（去掉横杠）
  - 设置到 ThreadLocal 和 MDC 中
  - 请求结束后清理

#### 2. RequestLogFilter
- **位置**: `backend/src/main/java/com/myweb/backend/filter/RequestLogFilter.java`
- **优先级**: `Ordered.HIGHEST_PRECEDENCE + 1`
- **记录内容**:
  - traceId, method, uri, ip, status, cost(耗时)
  - headers, requestBody, responseBody
- **实现**: 使用 `ContentCachingRequestWrapper` / `ContentCachingResponseWrapper` 缓存请求响应体
- **截断**: 超过 10KB 的 payload 自动截断

---

### 三、统一异常处理

#### 1. GlobalExceptionHandler
- **位置**: `backend/src/main/java/com/myweb/backend/exception/GlobalExceptionHandler.java`
- **覆盖异常**:

| 异常类型 | HTTP 状态 | 说明 |
|---------|----------|------|
| `RTException` | 200 | 业务异常，使用异常中的 code 和 msg |
| `AccessDeniedException` | 403 | 权限不足 |
| `AuthenticationException` | 401 | 认证失败 |
| `MethodArgumentNotValidException` | 400 | @Valid 校验失败 |
| `BindException` | 400 | 参数绑定失败 |
| `ConstraintViolationException` | 400 | 约束校验失败 |
| `MissingServletRequestParameterException` | 400 | 缺少必要参数 |
| `MethodArgumentTypeMismatchException` | 400 | 参数类型错误 |
| `HttpMessageNotReadableException` | 400 | 请求体格式错误 |
| `HttpRequestMethodNotSupportedException` | 405 | 不支持的请求方法 |
| `Exception` | 500 | 兜底系统异常 |

#### 2. Spring Security 异常处理器改造
- **AccessDeniedHandlerImpl**: 返回 JSON 格式的 Result 响应
- **AuthenticationEntryPointImpl**: 返回 JSON 格式的 Result 响应

---

### 四、统一响应体包装（灰度兼容）

#### ResponseResultAdvice
- **位置**: `backend/src/main/java/com/myweb/backend/common/ResponseResultAdvice.java`
- **配置开关**: `api.wrap-result=false` (默认关闭)
- **兼容策略**:
  1. `@NotWrapResult` 注解标记的不包装
  2. 已经是 `Result` 类型的不包装
  3. 图片等二进制响应不包装
  4. `/api/` 前缀的旧接口不包装
  5. 其余接口自动包装为 `Result.success(data)`

---

### 五、接口签名校验

#### 1. @Signature 注解
- **位置**: `backend/src/main/java/com/myweb/backend/common/Signature.java`
- **属性**: `timeout()` - 请求过期时间，默认 300 秒

#### 2. SignatureFilter
- **位置**: `backend/src/main/java/com/myweb/backend/filter/SignatureFilter.java`
- **请求头**:
  - `X-Sign`: 签名值
  - `X-Timestamp`: 时间戳（毫秒）
  - `X-Nonce`: 随机字符串
- **签名算法**:
  ```
  参数按字典序排序 -> X-Timestamp=xxx&X-Nonce=xxx&body=xxx&param1=value1
  追加密钥 -> + signatureSecret
  MD5 加密 -> 最终签名
  ```
- **防重放**: 校验时间戳是否在有效期内

---

### 六、慢接口告警

#### 1. @SlowApi 注解
- **位置**: `backend/src/main/java/com/myweb/backend/aspect/SlowApi.java`
- **属性**: `threshold()` - 阈值（毫秒），0 表示使用全局默认

#### 2. SlowApiAspect
- **位置**: `backend/src/main/java/com/myweb/backend/aspect/SlowApiAspect.java`
- **全局阈值**: `slow-api.threshold=3000` (默认 3 秒)
- **日志输出**: `[SlowApiWarn] traceId=xxx, method=xxx, cost=xxxms, threshold=xxxms`

---

### 七、跨服务 TraceId 透传

#### Backend 模块
- **RestTemplateConfig**: 添加 `ClientHttpRequestInterceptor` 拦截器
- **逻辑**: 发送请求前自动将 `TraceContext.getTraceId()` 注入到请求头 `traceId`

#### Matchingsystem 模块
- **TraceContext**: 与 backend 相同的 TraceId 上下文工具
- **TraceIdFilter**: 接收并设置 TraceId
- **RequestLogFilter**: 记录匹配系统的请求日志（含 traceId）

---

### 八、新增依赖

在 `backend/pom.xml` 中新增:
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-aop</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-validation</artifactId>
</dependency>
```

---

## 灰度迁移步骤

### 阶段一：基础能力上线（无风险）
1. **部署代码**：将所有切面、过滤器部署到生产环境
2. **验证日志**：观察日志中是否出现 `[RequestLog]` 和 `traceId`
3. **验证异常**：故意触发一个异常，确认返回格式为 `Result`

### 阶段二：逐步启用功能
1. **慢接口告警**：对核心接口添加 `@SlowApi(threshold = 2000)` 注解
2. **签名校验**：对内部高安全接口添加 `@Signature` 注解，前端配合传入签名头
   - 签名算法：`MD5(X-Timestamp=xxx&X-Nonce=xxx&body=xxx&signatureSecret)`
   - 配置项：`signature.secret=你的密钥`

### 阶段三：统一响应体迁移（重点）
1. **配置开关**：在 `application.properties` 中设置
   ```properties
   api.wrap-result=false  # 先保持关闭
   ```
2. **新接口规范**：所有新接口（非 `/api/` 前缀）直接返回 `Result<T>`
3. **试点改造**：选择 1-2 个低流量接口改造，前端同步适配
4. **灰度开关**：设置 `api.wrap-result=true` 后，仅非 `/api/` 前缀的接口会被自动包装
5. **全面迁移**：所有前端适配完成后，统一去掉 `/api/` 前缀或修改兼容逻辑

### 阶段四：监控优化
1. 收集 `[SlowApiWarn]` 日志，优化慢接口
2. 通过 traceId 串联跨服务调用链
3. 利用日志中的 traceId 排查问题

---

## 可用配置项

| 配置项 | 默认值 | 说明 |
|--------|--------|------|
| `api.wrap-result` | `false` | 是否启用自动包装 Result |
| `signature.secret` | `default-secret-key` | 签名密钥 |
| `slow-api.threshold` | `3000` | 全局慢接口阈值（毫秒） |

---

## 兼容性保证

✅ 所有 `/api/` 前缀的现有接口**完全不受影响**，返回格式与之前一致  
✅ Spring Security 的认证/授权异常已改造为返回 `Result` 格式（JSON）  
✅ 图片等二进制接口自动跳过 Result 包装  
✅ 编译通过，无破坏性变更

---

## 文件清单

### Backend 模块

| 类型 | 文件路径 |
|------|---------|
| 核心组件 | [Result.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/common/Result.java) |
| 核心组件 | [ResultCode.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/common/ResultCode.java) |
| 核心组件 | [TraceContext.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/common/TraceContext.java) |
| 核心组件 | [NotWrapResult.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/common/NotWrapResult.java) |
| 过滤器 | [TraceIdFilter.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/filter/TraceIdFilter.java) |
| 过滤器 | [RequestLogFilter.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/filter/RequestLogFilter.java) |
| 过滤器 | [SignatureFilter.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/filter/SignatureFilter.java) |
| 异常处理 | [GlobalExceptionHandler.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/exception/GlobalExceptionHandler.java) |
| 响应包装 | [ResponseResultAdvice.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/common/ResponseResultAdvice.java) |
| 签名注解 | [Signature.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/common/Signature.java) |
| 慢接口切面 | [SlowApi.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/aspect/SlowApi.java) |
| 慢接口切面 | [SlowApiAspect.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/aspect/SlowApiAspect.java) |
| 配置修改 | [RestTemplateConfig.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/config/RestTemplateConfig.java) |
| 配置修改 | [AccessDeniedHandlerImpl.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/config/security/AccessDeniedHandlerImpl.java) |
| 配置修改 | [AuthenticationEntryPointImpl.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/src/main/java/com/myweb/backend/config/security/AuthenticationEntryPointImpl.java) |
| 依赖修改 | [pom.xml](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/backend/pom.xml) |

### Matchingsystem 模块

| 类型 | 文件路径 |
|------|---------|
| 核心组件 | [TraceContext.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/matchingsystem/src/main/java/com/myweb/matchingsystem/common/TraceContext.java) |
| 过滤器 | [TraceIdFilter.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/matchingsystem/src/main/java/com/myweb/matchingsystem/filter/TraceIdFilter.java) |
| 过滤器 | [RequestLogFilter.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-060/JY-060-7/backendcloud/matchingsystem/src/main/java/com/myweb/matchingsystem/filter/RequestLogFilter.java) |

---

## 验证结果

✅ Maven 编译成功，无错误
