package com.myweb.backend.filter;

import com.alibaba.fastjson.JSON;
import com.myweb.backend.common.Result;
import com.myweb.backend.common.ResultCode;
import com.myweb.backend.common.Signature;
import com.myweb.backend.common.TraceContext;
import org.apache.commons.codec.digest.DigestUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ReadListener;
import javax.servlet.ServletException;
import javax.servlet.ServletInputStream;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import javax.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

@Component
public class SignatureFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(SignatureFilter.class);
    private static final String SIGN_HEADER = "X-Sign";
    private static final String TIMESTAMP_HEADER = "X-Timestamp";
    private static final String NONCE_HEADER = "X-Nonce";

    @Value("${signature.secret:default-secret-key}")
    private String signatureSecret;

    private final RequestMappingHandlerMapping handlerMapping;

    public SignatureFilter(RequestMappingHandlerMapping handlerMapping) {
        this.handlerMapping = handlerMapping;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        CachedBodyHttpServletRequest cachedRequest = new CachedBodyHttpServletRequest(httpRequest);

        if (!needSignatureCheck(cachedRequest)) {
            chain.doFilter(cachedRequest, response);
            return;
        }

        String sign = httpRequest.getHeader(SIGN_HEADER);
        String timestampStr = httpRequest.getHeader(TIMESTAMP_HEADER);
        String nonce = httpRequest.getHeader(NONCE_HEADER);

        if (sign == null || timestampStr == null || nonce == null) {
            writeErrorResponse(httpResponse, "签名参数缺失");
            return;
        }

        long timestamp;
        try {
            timestamp = Long.parseLong(timestampStr);
        } catch (NumberFormatException e) {
            writeErrorResponse(httpResponse, "时间戳格式错误");
            return;
        }

        long timeout = getSignatureTimeout(cachedRequest);
        if (System.currentTimeMillis() - timestamp > timeout) {
            writeErrorResponse(httpResponse, "请求已过期");
            return;
        }

        TreeMap<String, String> params = new TreeMap<>();
        params.put(TIMESTAMP_HEADER, timestampStr);
        params.put(NONCE_HEADER, nonce);

        String body = new String(cachedRequest.getCachedBody(), StandardCharsets.UTF_8);
        if (!body.isEmpty()) {
            params.put("body", body);
        }

        Map<String, String[]> parameterMap = httpRequest.getParameterMap();
        for (Map.Entry<String, String[]> entry : parameterMap.entrySet()) {
            params.put(entry.getKey(), String.join(",", entry.getValue()));
        }

        String signStr = buildSignString(params) + signatureSecret;
        String computedSign = DigestUtils.md5Hex(signStr);

        if (!computedSign.equalsIgnoreCase(sign)) {
            log.warn("签名校验失败, 期望: {}, 实际: {}, 签名字符串: {}", computedSign, sign, signStr);
            writeErrorResponse(httpResponse, "签名校验失败");
            return;
        }

        chain.doFilter(cachedRequest, response);
    }

    private boolean needSignatureCheck(HttpServletRequest request) {
        try {
            HandlerExecutionChain chain = handlerMapping.getHandler(request);
            if (chain != null && chain.getHandler() instanceof HandlerMethod) {
                HandlerMethod handlerMethod = (HandlerMethod) chain.getHandler();
                return handlerMethod.hasMethodAnnotation(Signature.class)
                        || handlerMethod.getBeanType().isAnnotationPresent(Signature.class);
            }
        } catch (Exception e) {
            log.warn("获取 HandlerMethod 失败: {}", e.getMessage());
        }
        return false;
    }

    private long getSignatureTimeout(HttpServletRequest request) {
        try {
            HandlerExecutionChain chain = handlerMapping.getHandler(request);
            if (chain != null && chain.getHandler() instanceof HandlerMethod) {
                HandlerMethod handlerMethod = (HandlerMethod) chain.getHandler();
                Signature signature = handlerMethod.getMethodAnnotation(Signature.class);
                if (signature == null) {
                    signature = handlerMethod.getBeanType().getAnnotation(Signature.class);
                }
                if (signature != null) {
                    return signature.timeout();
                }
            }
        } catch (Exception e) {
            log.warn("获取 Signature 注解失败: {}", e.getMessage());
        }
        return 300000;
    }

    private String buildSignString(TreeMap<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (sb.length() > 0) {
                sb.append("&");
            }
            sb.append(entry.getKey()).append("=").append(entry.getValue());
        }
        return sb.toString();
    }

    private void writeErrorResponse(HttpServletResponse response, String msg) throws IOException {
        response.setCharacterEncoding("utf-8");
        response.setContentType("application/json;charset=UTF-8");
        response.setStatus(HttpServletResponse.SC_NOT_ACCEPTABLE);
        PrintWriter writer = response.getWriter();
        Result<Void> result = Result.error(ResultCode.SIGNATURE_ERROR.getCode(), msg);
        result.setTraceId(TraceContext.getTraceId());
        writer.write(JSON.toJSONString(result));
    }

    private static class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {
        private final byte[] cachedBody;

        public CachedBodyHttpServletRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.cachedBody = StreamUtils.copyToByteArray(request.getInputStream());
        }

        public byte[] getCachedBody() {
            return cachedBody;
        }

        @Override
        public ServletInputStream getInputStream() {
            return new CachedBodyServletInputStream(this.cachedBody);
        }
    }

    private static class CachedBodyServletInputStream extends ServletInputStream {
        private final ByteArrayInputStream inputStream;

        public CachedBodyServletInputStream(byte[] cachedBody) {
            this.inputStream = new ByteArrayInputStream(cachedBody);
        }

        @Override
        public boolean isFinished() {
            return inputStream.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
        }

        @Override
        public int read() {
            return inputStream.read();
        }
    }
}
