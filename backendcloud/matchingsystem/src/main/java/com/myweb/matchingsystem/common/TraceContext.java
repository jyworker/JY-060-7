package com.myweb.matchingsystem.common;

import org.slf4j.MDC;

import java.util.UUID;

public final class TraceContext {

    public static final String TRACE_ID = "traceId";
    private static final ThreadLocal<String> TRACE_ID_HOLDER = new ThreadLocal<>();

    private TraceContext() {
    }

    public static String generateTraceId() {
        String traceId = UUID.randomUUID().toString().replace("-", "");
        TRACE_ID_HOLDER.set(traceId);
        MDC.put(TRACE_ID, traceId);
        return traceId;
    }

    public static void setTraceId(String traceId) {
        if (traceId != null && !traceId.isEmpty()) {
            TRACE_ID_HOLDER.set(traceId);
            MDC.put(TRACE_ID, traceId);
        }
    }

    public static String getTraceId() {
        String traceId = TRACE_ID_HOLDER.get();
        if (traceId == null) {
            traceId = MDC.get(TRACE_ID);
        }
        return traceId;
    }

    public static void removeTraceId() {
        TRACE_ID_HOLDER.remove();
        MDC.remove(TRACE_ID);
    }
}
