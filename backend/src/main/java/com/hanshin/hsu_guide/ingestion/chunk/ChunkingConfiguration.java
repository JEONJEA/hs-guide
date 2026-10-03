package com.hanshin.hsu_guide.ingestion.chunk;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ChunkingProperties.class)
public class ChunkingConfiguration {

	@Bean
	ChunkTokenCounter chunkTokenCounter() {
		return new JTokkitChunkTokenCounter();
	}

	@Bean
	DocumentChunker documentChunker(
			ChunkTokenCounter tokenCounter,
			ChunkingProperties properties) {
		StructuralTextParser parser = new StructuralTextParser(new HeadingDetector());
		TokenBoundTextSplitter splitter = new TokenBoundTextSplitter(tokenCounter);
		HeadingParagraphChunker paragraphs = new HeadingParagraphChunker(parser, splitter, tokenCounter, properties);
		return new AcademicCalendarChunker(new PhoneDirectoryChunker(paragraphs, tokenCounter, properties),
				tokenCounter, properties);
	}
}
