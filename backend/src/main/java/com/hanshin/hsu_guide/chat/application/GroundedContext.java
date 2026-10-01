package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.RetrievedChunk;
import com.hanshin.hsu_guide.retrieval.QueryCriteria;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GroundedContext {

	private final List<GroundedSource> sources;
	private final Map<String, GroundedSource> byId;
	private final QueryCriteria criteria;

	private GroundedContext(List<GroundedSource> sources, QueryCriteria criteria) {
		this.criteria = criteria;
		this.sources = List.copyOf(sources);
		Map<String, GroundedSource> index = new LinkedHashMap<>();
		for (GroundedSource source : sources) {
			if (index.putIfAbsent(source.sourceId(), source) != null) {
				throw new IllegalArgumentException("Source ids must be unique.");
			}
		}
		this.byId = Map.copyOf(index);
	}

	public static GroundedContext from(List<RetrievedChunk> chunks) {
		return from(chunks, null);
	}

	public static GroundedContext from(List<RetrievedChunk> chunks, QueryCriteria criteria) {
		List<GroundedSource> sources = java.util.stream.IntStream.range(0, chunks.size())
				.mapToObj(index -> new GroundedSource("S" + (index + 1), chunks.get(index)))
				.toList();
		return new GroundedContext(sources, criteria);
	}

	public QueryCriteria criteria() {
		return criteria;
	}

	public List<GroundedSource> sources() {
		return sources;
	}

	public GroundedSource find(String sourceId) {
		return byId.get(sourceId);
	}
}
