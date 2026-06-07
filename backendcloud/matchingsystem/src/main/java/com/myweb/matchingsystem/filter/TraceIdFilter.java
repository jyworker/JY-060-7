package com.myweb.matchingsystem.filter;

import com.myweb.matchingsystem.common.TraceContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        String traceId = httpRequest.getHeader(TraceContext.TRACE_ID);
        try {
            if (traceId == null || traceId.isEmpty()) {
                traceId = TraceContext.generateTraceId();
            } else {
                TraceContext.setTraceId(traceId);
            }
            chain.doFilter(request, response);
        } finally {
            TraceContext.removeTraceId();
        }
    }
}
