package com.hanshin.hsu_guide.common.error;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
public class RequestTraceFilter extends OncePerRequestFilter {

	public static final String ATTRIBUTE = RequestTraceFilter.class.getName() + ".traceId";
	public static final String HEADER = "X-Trace-Id";

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {
		String traceId = UUID.randomUUID().toString();
		request.setAttribute(ATTRIBUTE, traceId);
		response.setHeader(HEADER, traceId);
		MDC.put("traceId", traceId);
		try {
			filterChain.doFilter(request, response);
		}
		finally {
			MDC.remove("traceId");
		}
	}
}
