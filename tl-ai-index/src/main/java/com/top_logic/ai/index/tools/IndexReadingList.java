/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.index.tools;

import com.top_logic.ai.core.citation.CitationKinds;
import com.top_logic.ai.core.citation.ReadingList;
import com.top_logic.ai.core.citation.ReadingListBinding;
import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.search.query.Hit;
import com.top_logic.search.query.Hits;

/**
 * Puts the hits of a search on the reading list of the run, so an answer may cite and quote them.
 */
public final class IndexReadingList {

	private IndexReadingList() {
		// Static utility.
	}

	/**
	 * Registers each hit with the text the reader was shown; several chunks of one object are kept
	 * together, so a quote from any of them passes the citation check.
	 *
	 * <p>
	 * Outside a run nothing is bound and nothing is recorded.
	 * </p>
	 *
	 * @param hits
	 *        The page shown to the reader.
	 * @return The given hits.
	 */
	public static Hits register(Hits hits) {
		ReadingList list = ReadingListBinding.current();
		if (list == null) {
			return hits;
		}
		for (Hit hit : hits.hits()) {
			ReadSource known = list.find(hit.id());
			String text = hit.text();
			if (known != null && !known.text().isEmpty()) {
				text = known.text().contains(hit.text()) ? known.text() : known.text() + "\n[...]\n" + hit.text();
			}
			list.add(ReadSource.of(CitationKinds.objectKind(hit.object()), hit.id(), hit.label()).withText(text));
		}
		return hits;
	}

}
