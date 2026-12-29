/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import static junit.framework.Assert.*;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.basic.config.TypedConfiguration;

/**
 * What the evals on real models have in common: the part of a scenario file the system properties
 * select, and the report on its rows.
 */
final class EvalSelection {

	private EvalSelection() {
		// Static utility.
	}

	/**
	 * The configuration with only the arms, scenarios and repeats the system properties ask for.
	 *
	 * @param armsProperty
	 *        Name of the system property with the arms to run, comma-separated; all when unset.
	 * @param scenariosProperty
	 *        Name of the system property with the scenarios to run, comma-separated; all when unset.
	 * @param repeatsProperty
	 *        Name of the system property overriding the repeats of the file.
	 */
	static EvalConfig select(EvalConfig config, String armsProperty, String scenariosProperty,
			String repeatsProperty) {
		String arms = System.getProperty(armsProperty, "").strip();
		if (!arms.isEmpty()) {
			List<String> wanted = Arrays.stream(arms.split(",")).map(String::strip).toList();
			assertTrue("Unknown arm in -D" + armsProperty + "=" + arms,
				config.getArms().keySet().containsAll(wanted));
			config = EvalConfigs.restrictedTo(config, wanted);
		}
		EvalConfig result = TypedConfiguration.copy(config);
		String ids = System.getProperty(scenariosProperty, "").strip();
		if (!ids.isEmpty()) {
			Set<String> wanted = Arrays.stream(ids.split(",")).map(String::strip).collect(Collectors.toSet());
			result.getScenarios().removeIf(scenario -> !wanted.contains(scenario.getId()));
			assertEquals("Unknown scenario in -D" + scenariosProperty + "=" + ids, wanted.size(),
				result.getScenarios().size());
		}
		String repeats = System.getProperty(repeatsProperty, "").strip();
		if (!repeats.isEmpty()) {
			result.update(result.descriptor().getProperty(EvalConfig.REPEATS), Integer.valueOf(repeats));
		}
		EvalConfigs.check(result);
		return result;
	}

	/**
	 * Writes the rows to a file and prints them, and fails if none of them measured anything.
	 *
	 * @param name
	 *        Start of the name of the file.
	 */
	static void report(String name, List<RunRecord> rows) throws Exception {
		Path csv = outputFile(name);
		EvalCsv.write(csv, rows);
		System.out.println();
		System.out.println("Eval rows written to " + csv.toAbsolutePath());
		System.out.println();
		System.out.println(EvalReport.render(rows));
		for (RunRecord row : rows) {
			for (Verdict verdict : row.verdicts()) {
				System.out.println(row.scenarioId() + " / " + row.arm() + " #" + row.repeat() + " - "
					+ verdict.label() + ": " + (verdict.passed() ? "PASS" : "FAIL") + " - " + verdict.detail());
			}
		}

		assertFalse("The run produced no rows at all.", rows.isEmpty());
		assertTrue("No arm could be started, so this measured nothing. Reasons: "
			+ rows.stream().filter(r -> !r.outcome().ran()).map(RunRecord::error).distinct().toList(),
			rows.stream().anyMatch(r -> r.outcome().ran()));
	}

	private static Path outputFile(String name) {
		String configured = System.getProperty(TestEvalPmMatrix.OUTPUT_PROPERTY);
		if (configured != null && !configured.isEmpty()) {
			return Paths.get(configured);
		}
		String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now());
		return Paths.get("target", "eval", name + "-" + stamp + ".csv");
	}

}
