package com.hanshin.hsu_guide.infrastructure.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfiguration {

	@Bean
	OpenAPI hsuGuideOpenApi() {
		return new OpenAPI().info(new Info()
				.title("HSU Guide API")
				.version("v1")
				.description("한신대학교 공식 문서 기반 RAG API"));
	}
}
