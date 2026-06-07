package com.myweb.backend.config.security;

import com.alibaba.fastjson.JSON;
import com.myweb.backend.common.Result;
import com.myweb.backend.common.ResultCode;
import com.myweb.backend.common.TraceContext;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;

@Component
public class AuthenticationEntryPointImpl implements AuthenticationEntryPoint {
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException) throws IOException, ServletException {
        response.setCharacterEncoding("utf-8");
        response.setContentType("application/json;charset=UTF-8");
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        PrintWriter writer = response.getWriter();
        Result<Void> result = Result.error(ResultCode.UNAUTHORIZED.getCode(), authException.getMessage());
        result.setTraceId(TraceContext.getTraceId());
        writer.write(JSON.toJSONString(result));
    }
}
