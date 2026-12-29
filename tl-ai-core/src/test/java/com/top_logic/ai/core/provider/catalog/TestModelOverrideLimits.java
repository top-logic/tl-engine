/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import junit.framework.TestCase;

import com.top_logic.ai.core.provider.OutputLimit;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;

/**
 * Tests the limits of a model with an entry in {@code <model-overrides>}: a limit the entry sets
 * wins, one it leaves empty is the catalog's, and for a model the catalog does not list the output
 * limit is then not known.
 */
public class TestModelOverrideLimits extends TestCase {

	private static final ModelInfo LISTED = new ModelInfo("claude-test", null,
		new ModelInfo.ModelLimits(200_000, 64_000, 0), null, null, null, false, null);

	/** Positive limits are accepted. */
	public void testPositiveLimitsAreAccepted() throws ConfigurationException {
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(override("my-local", Integer.valueOf(1000), Integer.valueOf(100)));
		checker.check(override("my-local", null, null));
		assertEquals(0, checker.getFailures().size());
	}

	/** An override written only for prices keeps both limits of the catalog. */
	public void testOverrideWithoutLimitsKeepsTheCatalogLimits() {
		OverrideConfig override = override("claude-test", null, null);
		override.update(override.descriptor().getProperty(OverrideConfig.INPUT_PRICE), Double.valueOf(2));

		ModelInfo.ModelLimits limits = ModelCatalogEntry.overrideToModelInfo(override, LISTED).limits();

		assertEquals(200_000, limits.contextWindow());
		assertEquals(64_000, limits.maxOutput());
	}

	/** A limit the override sets replaces the catalog's. */
	public void testOverrideLimitsWin() {
		ModelInfo.ModelLimits limits = ModelCatalogEntry
			.overrideToModelInfo(override("claude-test", Integer.valueOf(1000), Integer.valueOf(100)), LISTED)
			.limits();

		assertEquals(1000, limits.contextWindow());
		assertEquals(100, limits.maxOutput());
	}

	/**
	 * A model the catalog does not list has no known output limit and the default context window,
	 * unless the override sets them.
	 */
	public void testUnlistedModel() {
		ModelInfo.ModelLimits unset =
			ModelCatalogEntry.overrideToModelInfo(override("my-local", null, null), null).limits();
		assertEquals(OverrideConfig.DEFAULT_CONTEXT_WINDOW, unset.contextWindow());
		assertEquals(OutputLimit.NONE, unset.maxOutput());

		ModelInfo.ModelLimits set = ModelCatalogEntry
			.overrideToModelInfo(override("my-local", Integer.valueOf(32_000), Integer.valueOf(4000)), null)
			.limits();
		assertEquals(32_000, set.contextWindow());
		assertEquals(4000, set.maxOutput());
	}

	/** A limit that is not positive is a configuration error. */
	public void testNonPositiveLimitIsRefused() throws ConfigurationException {
		assertRefused(override("my-local", Integer.valueOf(0), null));
		assertRefused(override("my-local", null, Integer.valueOf(0)));
		assertRefused(override("my-local", null, Integer.valueOf(-1)));
	}

	private static void assertRefused(OverrideConfig override) throws ConfigurationException {
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(override);
		assertEquals("A limit that is not positive must be refused.", 1, checker.getFailures().size());
		assertFalse(checker.getFailures().get(0).isWarning());
	}

	private static OverrideConfig override(String name, Integer contextWindow, Integer maxOutput) {
		OverrideConfig config = TypedConfiguration.newConfigItem(OverrideConfig.class);
		config.update(config.descriptor().getProperty(OverrideConfig.NAME_ATTRIBUTE), name);
		if (contextWindow != null) {
			config.update(config.descriptor().getProperty(OverrideConfig.CONTEXT_WINDOW), contextWindow);
		}
		if (maxOutput != null) {
			config.update(config.descriptor().getProperty(OverrideConfig.MAX_OUTPUT), maxOutput);
		}
		return config;
	}
}
