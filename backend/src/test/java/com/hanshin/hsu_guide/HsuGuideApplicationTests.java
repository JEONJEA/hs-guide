package com.hanshin.hsu_guide;

import com.hanshin.hsu_guide.ingestion.chunk.ChunkingProperties;
import com.hanshin.hsu_guide.ingestion.chunk.DocumentChunker;
import com.hanshin.hsu_guide.ingestion.embedding.ChunkEmbeddingClient;
import com.hanshin.hsu_guide.ingestion.embedding.IngestionProperties;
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
		assertThat(chunkingProperties.algorithmVersion()).isEqualTo("heading-paragraph-v1");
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

}
