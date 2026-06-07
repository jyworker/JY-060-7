package com.myweb.backend.common;

import com.alibaba.fastjson.JSON;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import javax.servlet.http.HttpServletRequest;

@ControllerAdvice
public class ResponseResultAdvice implements ResponseBodyAdvice<Object> {

    private static final String LEGACY_API_PREFIX = "/api/";

    @Value("${api.wrap-result:false}")
    private boolean wrapResultEnabled;

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return wrapResultEnabled;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        HttpServletRequest servletRequest = ((ServletServerHttpRequest) request).getServletRequest();
        String requestUri = servletRequest.getRequestURI();

        if (returnType.hasMethodAnnotation(NotWrapResult.class)) {
            return body;
        }

        Class<?> declaringClass = returnType.getDeclaringClass();
        if (declaringClass.isAnnotationPresent(NotWrapResult.class)) {
            return body;
        }

        if (body instanceof Result) {
            return body;
        }

        if (selectedContentType.includes(MediaType.IMAGE_JPEG)
                || selectedContentType.includes(MediaType.IMAGE_PNG)
                || selectedContentType.includes(MediaType.IMAGE_GIF)) {
            return body;
        }

        if (requestUri.startsWith(LEGACY_API_PREFIX)) {
            return body;
        }

        Result<Object> result = Result.success(body);
        if (body instanceof String) {
            return JSON.toJSONString(result);
        }
        return result;
    }
}
