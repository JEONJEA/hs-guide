package com.hanshin.hsu_guide;

import com.hanshin.hsu_guide.ingestion.chunk.ChunkingProperties;
import com.hanshin.hsu_guide.ingestion.chunk.DocumentChunker;
import com.hanshin.hsu_guide.ingestion.embedding.ChunkEmbeddingClient;
import com.hanshin.hsu_guide.ingestion.embedding.IngestionProperties;
import com.hanshin.hsu_guide.retrieval.QueryCriteria;
import com.hanshin.hsu_guide.retrieval.QueryFilterResolver;
import com.hanshin.hsu_guide.retrieval.QueryFilters;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class HsuGuideApplicationTests extends PostgresIntegrationTestSupport {
	@Autowired
	private ChatModel chatModel;

	@Autowired
	private EmbeddingModel embeddingModel;
	@Autowired
	private ChunkingProperties chunkingProperties;
	@Autowired
	private DocumentChunker documentChunker;
	@Autowired
	private IngestionProperties ingestionProperties;
	@Autowired
	private ChunkEmbeddingClient chunkEmbeddingClient;
	@Autowired
	private OpenAiEmbeddingProperties openAiEmbeddingProperties;
	@Autowired
	private DataSource dataSource;

	@Test
	void contextLoads() {
		assertThat(chatModel).isNotNull();
		assertThat(embeddingModel).isNotNull();
		assertThat(chunkingProperties.maxTokens()).isEqualTo(500);
		assertThat(chunkingProperties.overlapTokens()).isEqualTo(50);
		assertThat(chunkingProperties.algorithmVersion()).isEqualTo("heading-paragraph-v3");
		assertThat(documentChunker).isNotNull();
		assertThat(ingestionProperties.embeddingBatchSize()).isEqualTo(64);
		assertThat(ingestionProperties.embeddingMaxAttempts()).isEqualTo(3);
		assertThat(ingestionProperties.embeddingRetryInitialInterval()).isEqualTo(java.time.Duration.ofMillis(500));
		assertThat(ingestionProperties.embeddingRetryMultiplier()).isEqualTo(2.0);
		assertThat(ingestionProperties.embeddingRetryMaxInterval()).isEqualTo(java.time.Duration.ofSeconds(3));
		assertThat(openAiEmbeddingProperties.getMaxRetries()).isZero();
		assertThat(((HikariDataSource) dataSource).getDataSourceProperties()
				.getProperty("logServerErrorDetail")).isEqualTo("false");
		assertThat(chunkEmbeddingClient).isNotNull();
	}

	@Test
	void bindsConfiguredDepartmentAliases(@Autowired QueryFilterResolver resolver) {
		QueryCriteria criteria = resolver.resolve("21학번 컴공 졸업요건", QueryFilters.empty());

		assertThat(criteria.department()).isEqualTo("컴퓨터공학부");
		assertThat(criteria.admissionYear()).isEqualTo(2021);
		assertThat(resolver.resolve("24학번 AI SW 졸업학점", QueryFilters.empty()).department()).isEqualTo("AI·SW계열");
		assertThat(resolver.resolve("사복 23학번 졸업요건", QueryFilters.empty()).department()).isEqualTo("사회복지학");
		assertThat(resolver.resolve("23학번 소프트웨어 졸업하려면 이수학점이 몇이야", QueryFilters.empty()).department())
				.isEqualTo("AI·SW계열");
		assertThat(resolver.resolve("21학번 소프트웨어융합학부 졸업학점", QueryFilters.empty()).department())
				.isEqualTo("소프트웨어융합학부");
	}

}
