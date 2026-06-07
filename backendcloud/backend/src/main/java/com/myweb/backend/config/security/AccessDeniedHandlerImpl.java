package com.myweb.backend.config.security;

import com.alibaba.fastjson.JSON;
import com.myweb.backend.common.Result;
import com.myweb.backend.common.ResultCode;
import com.myweb.backend.common.TraceContext;
import com.myweb.backend.pojo.User;
import com.myweb.backend.service.impl.utils.UserDetailsImpl;
import com.myweb.backend.service.prohibit.ProhibitService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;

@Component
public class AccessDeniedHandlerImpl implements AccessDeniedHandler {
    @Autowired
    private ProhibitService prohibitService;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException) throws IOException, ServletException {
        response.setCharacterEncoding("utf-8");
        response.setContentType("application/json;charset=UTF-8");
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        PrintWriter writer = response.getWriter();
        try {
            UserDetailsImpl user = (UserDetailsImpl) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
            prohibitService.addUserViolationNum(user.getUser().getId());
        } catch (Exception ignored) {
        }
        Result<Void> result = Result.error(ResultCode.FORBIDDEN);
        result.setTraceId(TraceContext.getTraceId());
        writer.write(JSON.toJSONString(result));
    }
}
