package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.ingestion.embedding.ChunkEmbeddingClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RetrievalProperties.class)
public class RetrievalConfiguration {

	@Bean
	DepartmentDictionary departmentDictionary(RetrievalProperties properties) {
		return new DepartmentDictionary(properties.departments(), properties.aliasesByDepartment());
	}

	@Bean
	QueryFilterResolver queryFilterResolver(DepartmentDictionary departmentDictionary) {
		return new QueryFilterResolver(departmentDictionary);
	}

	@Bean
	QueryEmbeddingClient queryEmbeddingClient(ChunkEmbeddingClient embeddingClient) {
		return new QueryEmbeddingClient(embeddingClient);
	}

	@Bean
	RetrievalService retrievalService(
			QueryFilterResolver filterResolver,
			QueryEmbeddingClient embeddingClient,
			VectorSearchStore searchStore,
			RetrievalProperties properties) {
		return new RetrievalService(filterResolver, embeddingClient, searchStore, properties);
	}
}
