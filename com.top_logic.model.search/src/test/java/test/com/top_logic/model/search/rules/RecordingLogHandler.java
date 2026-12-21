/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.rules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.top_logic.element.boundsec.manager.LogHandler;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.model.cs.TLObjectChangeSet;

/**
 * {@link LogHandler} recording the rules that were computed completely.
 */
public class RecordingLogHandler implements LogHandler {

	/** The roles appended to the configured ID of a rule in {@link RoleProvider#getId()}. */
	private static final Pattern ROLE_SUFFIX = Pattern.compile("_TestScriptPathElement\\..*");

	private final List<Set<String>> _rounds = new ArrayList<>();

	@SuppressWarnings("rawtypes")
	@Override
	public void logSecurityUpdate(TLObjectChangeSet change, Map someRulesToObjectsMap, Set aInvalidObjects) {
		// Not recorded.
	}

	@Override
	public synchronized void logCompleteRules(int round, Set<RoleProvider> rules) {
		Set<String> ids = new HashSet<>();
		for (RoleProvider rule : rules) {
			ids.add(ROLE_SUFFIX.matcher(rule.getId()).replaceFirst(""));
		}
		_rounds.add(ids);
	}

	/**
	 * The configured IDs of the rules computed completely in each round since the last call.
	 */
	public synchronized List<Set<String>> fetchRounds() {
		List<Set<String>> result = new ArrayList<>(_rounds);
		_rounds.clear();
		return result;
	}

}
