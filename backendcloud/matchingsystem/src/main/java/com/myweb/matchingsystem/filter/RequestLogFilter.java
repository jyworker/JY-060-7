package com.myweb.matchingsystem.filter;

import com.myweb.matchingsystem.common.TraceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RequestLogFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(RequestLogFilter.class);
    private static final int MAX_PAYLOAD_LENGTH = 1024 * 10;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        ContentCachingRequestWrapper requestWrapper = new ContentCachingRequestWrapper(httpRequest);
        ContentCachingResponseWrapper responseWrapper = new ContentCachingResponseWrapper(httpResponse);

        long startTime = System.currentTimeMillis();
        String traceId = TraceContext.getTraceId();
        String requestUri = requestWrapper.getRequestURI();
        String method = requestWrapper.getMethod();
        String ip = requestWrapper.getRemoteAddr();

        try {
            chain.doFilter(requestWrapper, responseWrapper);
        } finally {
            long costTime = System.currentTimeMillis() - startTime;
            int status = responseWrapper.getStatus();

            String requestBody = getRequestBody(requestWrapper);
            String responseBody = getResponseBody(responseWrapper);

            log.info("[MatchingRequestLog] traceId={}, method={}, uri={}, ip={}, status={}, cost={}ms, " +
                            "requestBody={}, responseBody={}",
                    traceId, method, requestUri, ip, status, costTime,
                    truncate(requestBody), truncate(responseBody));

            responseWrapper.copyBodyToResponse();
        }
    }

    private String getRequestBody(ContentCachingRequestWrapper requestWrapper) {
        byte[] content = requestWrapper.getContentAsByteArray();
        if (content.length > 0) {
            return new String(content, StandardCharsets.UTF_8);
        }
        return "";
    }

    private String getResponseBody(ContentCachingResponseWrapper responseWrapper) {
        byte[] content = responseWrapper.getContentAsByteArray();
        if (content.length > 0) {
            return new String(content, StandardCharsets.UTF_8);
        }
        return "";
    }

    private String truncate(String str) {
        if (str == null) {
            return "";
        }
        if (str.length() > MAX_PAYLOAD_LENGTH) {
            return str.substring(0, MAX_PAYLOAD_LENGTH) + "...(truncated)";
        }
        return str;
    }
}
