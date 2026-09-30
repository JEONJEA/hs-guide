package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.QueryCriteria;

/**
 * A question ready for retrieval.
 *
 * @param searchQuestion   text used for the query embedding and the answer prompt
 * @param originalQuestion the question the student first asked, kept across clarification turns
 * @param criteria         resolved conditions including the reference date
 * @param clarification    missing conditions, or null when retrieval can proceed
 */
public record PreparedQuestion(
		String searchQuestion,
		String originalQuestion,
		QueryCriteria criteria,
		Clarification clarification) {

	public boolean needsClarification() {
		return clarification != null;
	}
}
