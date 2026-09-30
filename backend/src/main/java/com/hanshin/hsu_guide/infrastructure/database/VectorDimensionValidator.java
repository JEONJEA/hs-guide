package com.hanshin.hsu_guide.infrastructure.database;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class VectorDimensionValidator implements ApplicationRunner {

	private static final String EMBEDDING_COLUMN_TYPE_SQL = """
			SELECT format_type(attribute.atttypid, attribute.atttypmod)
			FROM pg_attribute attribute
			JOIN pg_class table_definition ON table_definition.oid = attribute.attrelid
			JOIN pg_namespace schema_definition ON schema_definition.oid = table_definition.relnamespace
			WHERE schema_definition.nspname = current_schema()
			  AND table_definition.relname = 'document_chunks'
			  AND attribute.attname = 'embedding'
			  AND attribute.attnum > 0
			  AND NOT attribute.attisdropped
			""";

	private final JdbcTemplate jdbcTemplate;
	private final int configuredDimensions;

	public VectorDimensionValidator(
			JdbcTemplate jdbcTemplate,
			@Value("${hsu.embedding.dimensions}") int configuredDimensions) {
		this.jdbcTemplate = jdbcTemplate;
		this.configuredDimensions = configuredDimensions;
	}

	@Override
	public void run(ApplicationArguments args) {
		String actualType = jdbcTemplate.queryForObject(EMBEDDING_COLUMN_TYPE_SQL, String.class);
		String expectedType = "vector(" + configuredDimensions + ")";
		if (!expectedType.equals(actualType)) {
			throw new IllegalStateException(
					"Embedding dimension mismatch: configuration expects %s but database column is %s"
							.formatted(expectedType, actualType));
		}
	}
}
