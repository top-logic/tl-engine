/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.health;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ReasoningEffort;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.provider.catalog.ModelInfo;

/**
 * Tests that a run's sampling options are rebuilt for the model it fails over to rather than
 * carried across as they were.
 *
 * @see ModelOptions#forTarget(Map, String, ModelRef, ModelInfo)
 */
public class TestModelOptions extends TestCase {

	private static final ModelRef TARGET = new ModelRef("provider", "test");

	private static final ReasoningSetting MEDIUM = new ReasoningSetting.Level(ReasoningEffort.MEDIUM, ReasoningEffort.MEDIUM, "medium");

	private static final ReasoningSetting HIGH = new ReasoningSetting.Level(ReasoningEffort.HIGH, ReasoningEffort.HIGH, "high");

	private static final Map<String, Object> ANTHROPIC_RUN = Map.of(
		"temperature", Double.valueOf(0.4),
		"topP", Double.valueOf(0.9),
		"top_k", Integer.valueOf(40),
		"cacheTtl", "1h",
		ProviderRequest.REASONING, MEDIUM);

	private static final Map<String, Object> OPENAI_RUN = Map.of(
		"temperature", Double.valueOf(0.4),
		ProviderRequest.REASONING, HIGH,
		ProviderRequest.REASONING_SUMMARY, "auto");

	/** Anthropic's cache lifetime and top-k do not reach an OpenAI model, the wished effort does. */
	public void testAnthropicOptionsDoNotTravelToOpenAI() {
		Map<String, Object> result = ModelOptions.forTarget(ANTHROPIC_RUN, "openai", TARGET, model(true, true));

		assertEquals(Map.of("temperature", Double.valueOf(0.4), "topP", Double.valueOf(0.9),
			ProviderRequest.REASONING, MEDIUM), result);
	}

	/** OpenAI's summary does not reach an Anthropic model, the wished effort does. */
	public void testOpenAIOptionsDoNotTravelToAnthropic() {
		Map<String, Object> result = ModelOptions.forTarget(OPENAI_RUN, "anthropic", TARGET, model(true, true));

		assertEquals(Map.of("temperature", Double.valueOf(0.4), ProviderRequest.REASONING, HIGH), result);
	}

	/** Staying with the same vendor keeps everything it understands. */
	public void testSameVendorKeepsItsOwnOptions() {
		Map<String, Object> result = ModelOptions.forTarget(ANTHROPIC_RUN, "anthropic", TARGET, model(true, true));

		assertEquals(ANTHROPIC_RUN, result);
	}

	/** A model that takes no temperature is sent none - sending one is an error, not a no-op. */
	public void testTemperatureIsDroppedForAModelThatRefusesIt() {
		Map<String, Object> result = ModelOptions.forTarget(ANTHROPIC_RUN, "anthropic", TARGET, model(false, true));

		assertFalse(result.containsKey("temperature"));
		assertFalse(result.containsKey("topP"));
		assertEquals(MEDIUM, result.get(ProviderRequest.REASONING));
	}

	/** A model that does not reason is not asked to. */
	public void testReasoningIsDroppedForAModelWithoutIt() {
		Map<String, Object> result = ModelOptions.forTarget(OPENAI_RUN, "openai", TARGET, model(true, false));

		assertEquals(Map.of("temperature", Double.valueOf(0.4),
			ProviderRequest.REASONING, new ReasoningSetting.Unset(ReasoningEffort.HIGH)), result);
	}

	/**
	 * A model the catalog does not know keeps the vendor-neutral keys, which is what the
	 * {@code AgentFactory} does with an unknown model too.
	 */
	public void testUnknownTargetKeepsTheNeutralKeys() {
		Map<String, Object> result = ModelOptions.forTarget(ANTHROPIC_RUN, "anthropic", TARGET, null);

		Map<String, Object> expected = new HashMap<>(ANTHROPIC_RUN);
		expected.put(ProviderRequest.REASONING, new ReasoningSetting.Unset(ReasoningEffort.MEDIUM));
		assertEquals(expected, result);
	}

	/** A provider nothing could be said about gets only what every provider understands. */
	public void testUnknownProviderGetsOnlyTheNeutralKeys() {
		Map<String, Object> result = ModelOptions.forTarget(ANTHROPIC_RUN, null, TARGET, model(true, true));

		assertEquals(Map.of("temperature", Double.valueOf(0.4), "topP", Double.valueOf(0.9),
			ProviderRequest.REASONING, MEDIUM), result);
	}

	/** The wish is kept, so that every model of a chain gets the level nearest to it. */
	public void testEffortIsResolvedAgain() {
		Map<String, Object> low = ModelOptions.forTarget(OPENAI_RUN, "openai", TARGET, model(true, true, "low"));
		assertEquals(new ReasoningSetting.Level(ReasoningEffort.HIGH, ReasoningEffort.LOW, "low"),
			low.get(ProviderRequest.REASONING));

		Map<String, Object> none = ModelOptions.forTarget(low, "openai", TARGET, null);
		assertEquals(HIGH, ModelOptions.forTarget(none, "openai", TARGET, model(true, true))
			.get(ProviderRequest.REASONING));
	}

	private static ModelInfo model(boolean temperature, boolean reasoning) {
		return model(temperature, reasoning, "low", "medium", "high");
	}

	private static ModelInfo model(boolean temperature, boolean reasoning, String... levelNames) {
		List<String> levels = List.of(levelNames);
		return new ModelInfo("test", "Test",
			new ModelInfo.ModelLimits(200_000, 8_192, 200_000),
			new ModelInfo.ModelCapabilities(reasoning, true, temperature, false, false,
				new ModelInfo.ModelModalities(List.of("text"), List.of("text")), null,
				new ModelInfo.ReasoningOptions(levels, false, null)),
			null, null, false, null);
	}
}
