package com.myweb.backend.common;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ResultCode {

    SUCCESS(200, "操作成功"),
    ERROR(500, "服务器异常"),
    PARAM_ERROR(400, "参数校验失败"),
    UNAUTHORIZED(401, "未授权访问"),
    FORBIDDEN(403, "权限不足"),
    NOT_FOUND(404, "资源不存在"),
    SIGNATURE_ERROR(406, "签名校验失败"),
    REQUEST_TIMEOUT(408, "请求超时"),
    SLOW_API_WARN(601, "慢接口告警");

    private final Integer code;
    private final String msg;
}
