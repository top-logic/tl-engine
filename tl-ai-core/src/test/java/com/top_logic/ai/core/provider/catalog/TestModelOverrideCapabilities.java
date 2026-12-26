/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo.InterleavedConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelCapabilities;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelDates;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelLimits;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelModalities;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.catalog.ModelInfo.TokenBudget;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Tests the capabilities of a model with an entry in {@code <model-overrides>}: what the entry states
 * replaces what the catalog says, everything else is the catalog's.
 *
 * @see TestModelOverrideLimits
 * @see TestModelPrices
 */
public class TestModelOverrideCapabilities extends TestCase {

	private static final ReasoningOptions CATALOG_OPTIONS =
		new ReasoningOptions(List.of("low", "high"), true, new TokenBudget(1024, 32000));

	/** A model that differs in every capability from {@link ModelCatalogEntry#DEFAULT_CAPABILITIES}. */
	private static final ModelInfo LISTED = new ModelInfo("m", "family", new ModelLimits(200_000, 64_000, 0),
		new ModelCapabilities(true, false, false, true, true,
			new ModelModalities(List.of("text", "image"), List.of("text")), new InterleavedConfig("details"),
			CATALOG_OPTIONS),
		null, new ModelDates("2026-01", "2026-02", "2026-03"), true, "beta");

	/** Parsing a configuration needs the module system. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestModelOverrideCapabilities.class));
	}

	/** An override that states nothing changes nothing. */
	public void testEverythingIsInherited() throws ConfigurationException {
		assertEquals(LISTED, resolve("", LISTED));
	}

	/** Each stated capability replaces that of the catalog, the others stay. */
	public void testStatedCapabilities() throws ConfigurationException {
		ModelCapabilities result = resolve("tool-call='true' temperature='true'", LISTED).capabilities();

		assertTrue(result.toolCall());
		assertTrue(result.temperature());
		assertTrue(result.reasoning());
		assertTrue(result.attachment());
		assertEquals(LISTED.capabilities().modalities(), result.modalities());
		assertEquals(CATALOG_OPTIONS, result.reasoningOptions());
	}

	/** Stating one of the reasoning options replaces all of the catalog. */
	public void testStatedOptionsReplaceTheCatalog() throws ConfigurationException {
		assertEquals(new ReasoningOptions(List.of("none", "xhigh"), false, null),
			options("reasoning-levels='none, xhigh'", LISTED));
		assertEquals(new ReasoningOptions(List.of(), true, null), options("reasoning-switch='true'", LISTED));
		assertEquals("The reasoning cannot be controlled.", ReasoningOptions.NONE,
			options("reasoning-switch='false'", LISTED));
		assertEquals(new ReasoningOptions(List.of(), false, new TokenBudget(null, 8000)),
			options("reasoning-max-budget='8000'", LISTED));
	}

	/** Who says how the reasoning is switched off says that it can be, and nothing else. */
	public void testOffParametersImplyTheSwitch() throws ConfigurationException {
		String off = "reasoning-off-parameters='{\"a\": false}' ";
		ReasoningOptions onlySwitch = new ReasoningOptions(List.of(), true, null);

		ModelCapabilities unlisted = resolve(off, null).capabilities();
		assertTrue(unlisted.reasoning());
		assertEquals(onlySwitch, unlisted.reasoningOptions());

		TokenBudget budget = new TokenBudget(1024, 32000);
		ModelInfo levels = new ModelInfo("m", "family", LISTED.limits(),
			new ModelCapabilities(true, true, true, false, false, null, null,
				new ReasoningOptions(List.of("low", "high"), false, budget)),
			null, null, false, null);
		assertEquals(new ReasoningOptions(List.of("low", "high"), true, budget), options(off, levels));

		assertEquals("Other stated options replace the catalog.", new ReasoningOptions(List.of("max"), true, null),
			options(off + "reasoning-levels='max'", levels));
		assertEquals(ReasoningOptions.NONE, options(off + "reasoning-switch='false'", levels));
		assertNull(options(off + "reasoning='false'", levels));
		assertFalse(resolve(off + "reasoning='false'", null).capabilities().reasoning());
	}

	/** A model that does not reason has no reasoning options. */
	public void testNoReasoning() throws ConfigurationException {
		ModelCapabilities inherited = resolve("reasoning='false'", LISTED).capabilities();
		assertFalse(inherited.reasoning());
		assertNull(inherited.reasoningOptions());

		ModelCapabilities stated = resolve("reasoning='false' reasoning-levels='low'", null).capabilities();
		assertFalse(stated.reasoning());
		assertNull(stated.reasoningOptions());
	}

	/** Without a catalog entry, an override that states nothing gives the default capabilities. */
	public void testUnlistedModel() throws ConfigurationException {
		assertEquals(ModelCatalogEntry.DEFAULT_CAPABILITIES, resolve("", null).capabilities());
	}

	/** Whoever says how the reasoning is controlled says that the model reasons. */
	public void testOptionsImplyReasoning() throws ConfigurationException {
		ModelCapabilities result = resolve(
			"reasoning-levels='low,high' reasoning-switch='true' reasoning-min-budget='0' reasoning-max-budget='100'",
			null).capabilities();

		assertTrue(result.reasoning());
		assertTrue(result.toolCall());
		assertEquals(new ReasoningOptions(List.of("low", "high"), true, new TokenBudget(0, 100)),
			result.reasoningOptions());
	}

	/** A reasoning model whose override says nothing about the options: they are not known. */
	public void testReasoningWithoutOptions() throws ConfigurationException {
		ModelCapabilities result = resolve("reasoning='true'", null).capabilities();

		assertTrue(result.reasoning());
		assertNull(result.reasoningOptions());
	}

	/** A budget range that ends before it starts, or below zero, is a configuration error. */
	public void testInvalidBudget() throws ConfigurationException {
		assertValid(true, "reasoning-min-budget='100' reasoning-max-budget='100'");
		assertValid(true, "reasoning-max-budget='100'");
		assertValid(false, "reasoning-min-budget='200' reasoning-max-budget='100'");
		assertValid(false, "reasoning-min-budget='-1'");
		assertValid(false, "reasoning-max-budget='0'");
	}

	private static void assertValid(boolean expected, String attributes) throws ConfigurationException {
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(parse(attributes));
		assertEquals(attributes, expected, checker.getFailures().isEmpty());
	}

	private static ReasoningOptions options(String attributes, ModelInfo catalog) throws ConfigurationException {
		return resolve(attributes, catalog).capabilities().reasoningOptions();
	}

	private static ModelInfo resolve(String attributes, ModelInfo catalog) throws ConfigurationException {
		return ModelCatalogEntry.overrideToModelInfo(parse(attributes), catalog);
	}

	private static OverrideConfig parse(String attributes) throws ConfigurationException {
		return (OverrideConfig) TypedConfiguration.parse(CharacterContents.newContent(
			"<model xmlns:config='http://www.top-logic.com/ns/config/6.0' config:interface='"
				+ OverrideConfig.class.getName() + "' name='m' " + attributes + "/>"));
	}
}
