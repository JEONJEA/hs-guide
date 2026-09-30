package com.hanshin.hsu_guide.evaluation;

import java.util.List;

public record EvaluationDataset(int version, List<EvaluationCase> cases, String sha256) {

	public EvaluationDataset {
		cases = cases == null ? List.of() : List.copyOf(cases);
	}
}
