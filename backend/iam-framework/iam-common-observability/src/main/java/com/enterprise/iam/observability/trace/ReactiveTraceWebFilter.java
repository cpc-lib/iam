package com.enterprise.iam.observability.trace;

import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Reactive WebFlux filter for iam-gateway: ensures every inbound request carries a
 * sanitized {@code X-Trace-Id}, {@code X-Request-Id}, and W3C {@code traceparent} header
 * downstream to all microservices and mirrors them on the HTTP response.
 */
public final class ReactiveTraceWebFilter implements WebFilter, Ordered {

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 5;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        TraceContextConstants.ParsedTraceContext ctx = TraceContextConstants.resolve(
                request.getHeaders().getFirst(TraceContextConstants.HEADER_TRACEPARENT),
                request.getHeaders().getFirst(TraceContextConstants.HEADER_TRACE_ID),
                request.getHeaders().getFirst(TraceContextConstants.HEADER_REQUEST_ID));

        ServerHttpRequest mutatedRequest = request.mutate()
                .headers(headers -> {
                    headers.set(TraceContextConstants.HEADER_TRACE_ID, ctx.traceId());
                    headers.set(TraceContextConstants.HEADER_REQUEST_ID, ctx.requestId());
                    headers.set(TraceContextConstants.HEADER_TRACEPARENT, ctx.traceparent());
                })
                .build();

        exchange.getResponse().getHeaders()
                .set(TraceContextConstants.HEADER_TRACE_ID, ctx.traceId());
        exchange.getResponse().getHeaders()
                .set(TraceContextConstants.HEADER_TRACEPARENT, ctx.traceparent());

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }
}
