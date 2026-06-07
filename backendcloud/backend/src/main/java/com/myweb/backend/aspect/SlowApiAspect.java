package com.myweb.backend.aspect;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class SlowApiAspect {

    private static final Logger log = LoggerFactory.getLogger(SlowApiAspect.class);
    private static final String SLOW_API_LOG_TEMPLATE = "[SlowApiWarn] traceId={}, method={}, uri={}, cost={}ms, threshold={}ms, args={}";

    @Value("${slow-api.threshold:3000}")
    private long defaultThreshold;

    @Around("@annotation(com.myweb.backend.aspect.SlowApi) || @within(com.myweb.backend.aspect.SlowApi)")
    public Object aroundSlowApi(ProceedingJoinPoint joinPoint) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        SlowApi slowApi = getSlowApiAnnotation(joinPoint);

        long threshold = slowApi != null && slowApi.threshold() > 0
                ? slowApi.threshold()
                : defaultThreshold;

        long startTime = System.currentTimeMillis();
        try {
            return joinPoint.proceed();
        } finally {
            long costTime = System.currentTimeMillis() - startTime;
            if (costTime > threshold) {
                String methodName = signature.getDeclaringTypeName() + "." + signature.getName();
                log.warn(SLOW_API_LOG_TEMPLATE,
                        com.myweb.backend.common.TraceContext.getTraceId(),
                        methodName,
                        "",
                        costTime,
                        threshold,
                        joinPoint.getArgs());
            }
        }
    }

    private SlowApi getSlowApiAnnotation(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        SlowApi methodAnnotation = signature.getMethod().getAnnotation(SlowApi.class);
        if (methodAnnotation != null) {
            return methodAnnotation;
        }
        return signature.getMethod().getDeclaringClass().getAnnotation(SlowApi.class);
    }
}
