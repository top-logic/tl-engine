/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.health;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.ai.core.agent.AgentTuning;
import com.top_logic.ai.core.provider.ConfiguredModel;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.ModelRefFormat;

/**
 * Where a run goes when the model it was configured with cannot answer.
 *
 * <p>
 * Empty by default, and an empty section changes nothing: a run that loses its model fails exactly
 * as it did before. An installation that lists a fallback buys the other behaviour - the run
 * continues on the next healthy model of the chain, and the switch is recorded on the run so an
 * operator sees why it ended up somewhere else than configured.
 * </p>
 *
 * <p>
 * The chain is looked up by model <em>name</em>, whichever provider serves it: a fallback is about
 * the model an agent asked for, and the agents that ask for the same model want the same way out.
 * A fallback entry is a {@link ModelRef} and may name its own provider, which is how the same model
 * served by two accounts - or by Anthropic and by Bedrock - becomes a fallback for itself.
 * </p>
 *
 * @see ModelAvailability
 */
@TagName("failover")
@DisplayOrder({
	FailoverConfig.CHAINS,
	FailoverConfig.RATE_LIMIT_WAIT_SECONDS,
	FailoverConfig.CAPACITY_TTL_SECONDS,
	FailoverConfig.QUOTA_TTL_SECONDS,
	FailoverConfig.TRANSIENT_TTL_SECONDS,
})
public interface FailoverConfig extends ConfigPart {

	/** Configuration property name for {@link #getQuotaTtlSeconds()}. */
	String QUOTA_TTL_SECONDS = "quota-ttl-seconds";

	/** Configuration property name for {@link #getCapacityTtlSeconds()}. */
	String CAPACITY_TTL_SECONDS = "capacity-ttl-seconds";

	/** Configuration property name for {@link #getTransientTtlSeconds()}. */
	String TRANSIENT_TTL_SECONDS = "transient-ttl-seconds";

	/** Configuration property name for {@link #getRateLimitWaitSeconds()}. */
	String RATE_LIMIT_WAIT_SECONDS = "rate-limit-wait-seconds";

	/** Configuration property name for {@link #getChains()}. */
	String CHAINS = "chains";

	/**
	 * How long a model is not used after its provider reported that the quota of the account is
	 * used up or that the API key is rejected, in seconds.
	 *
	 * <p>
	 * During this time, runs go to the fallback models at once. This only has an effect for runs of
	 * a model that has fallback models: a run of a model without fallback models always calls its
	 * model. The default is one day, because such a fault does not end by itself. Enter a shorter
	 * time if the quota of the account is filled up more often, e.g. every hour.
	 * </p>
	 *
	 * <p>
	 * With the value {@code 0}, the model is not used until an administrator releases it with the
	 * TL-Script function <code>aiModelHealthReset</code>, or until the service is restarted.
	 * </p>
	 *
	 * @implNote The lifetime of a {@link HealthCause#QUOTA} mark of the {@link ModelAvailability}.
	 *
	 * @see #QUOTA_TTL_SECONDS
	 */
	@Name(QUOTA_TTL_SECONDS)
	@Label("Lockout after exhausted quota or rejected key (s)")
	@IntDefault(86_400)
	@Advanced
	int getQuotaTtlSeconds();

	/**
	 * How long a model is not used after its provider reported that it is overloaded or receives
	 * too many requests, in seconds.
	 *
	 * <p>
	 * The run that got this answer has repeated its request before, and continues on a fallback
	 * model. During the time entered here, other runs go to the fallback models at once. This only
	 * has an effect for runs of a model that has fallback models. The default of 30 seconds lets the
	 * next conversation start on the configured model again. Enter a longer time if the model stays
	 * overloaded for minutes and every run loses time with attempts that fail.
	 * </p>
	 *
	 * <p>
	 * With the value {@code 0}, the model is not used until an administrator releases it with the
	 * TL-Script function <code>aiModelHealthReset</code>, or until the service is restarted.
	 * </p>
	 *
	 * @implNote The lifetime of a {@link HealthCause#CAPACITY} mark of the {@link ModelAvailability}.
	 *
	 * @see #CAPACITY_TTL_SECONDS
	 */
	@Name(CAPACITY_TTL_SECONDS)
	@Label("Lockout after overload (s)")
	@IntDefault(30)
	@Advanced
	int getCapacityTtlSeconds();

	/**
	 * How long the service remembers a failure of a model whose cause it does not know, in
	 * seconds.
	 *
	 * <p>
	 * Such a failure does not lock the model: the run that got it continues on a fallback model,
	 * and other runs still call the model. While the failure is remembered, the TL-Script function
	 * <code>aiModelHealth</code> lists it, and the conversation step that failed does not call the model
	 * a second time. Change the value if failures must be visible for a longer or a shorter time.
	 * </p>
	 *
	 * <p>
	 * With the value {@code 0}, the failure is remembered until an administrator removes it with
	 * the TL-Script function <code>aiModelHealthReset</code>, or until the service is restarted.
	 * </p>
	 *
	 * @implNote The lifetime of a {@link HealthCause#TRANSIENT} mark of the
	 *           {@link ModelAvailability}.
	 *
	 * @see #TRANSIENT_TTL_SECONDS
	 */
	@Name(TRANSIENT_TTL_SECONDS)
	@Label("Memory of failures of unknown cause (s)")
	@IntDefault(300)
	@Advanced
	int getTransientTtlSeconds();

	/**
	 * How long a run waits in total for a model that answers "too many requests" (HTTP 429), in
	 * seconds. After this time, the conversation step fails with the error of the model.
	 *
	 * <p>
	 * The run asks again with growing pauses, never sooner than the provider asks for, and the chat
	 * shows the user that the agent is waiting. The wait applies to a run that has no further
	 * fallback model: a run with a fallback model switches to it after a few attempts instead.
	 * Enter at least the time that one request of the slowest model takes, because the model is
	 * usually held by another request of the same API key.
	 * </p>
	 *
	 * <p>
	 * With the value {@code 0}, the run does not wait: the conversation step fails at once.
	 * </p>
	 *
	 * @see #RATE_LIMIT_WAIT_SECONDS
	 */
	@Name(RATE_LIMIT_WAIT_SECONDS)
	@Label("Wait at rate limit (s)")
	@IntDefault(AgentTuning.DEFAULT_RATE_LIMIT_WAIT_SECONDS)
	@Advanced
	int getRateLimitWaitSeconds();

	/**
	 * The fallback chains, keyed by the model they are the way out of.
	 *
	 * <p>
	 * A model that is not listed has no fallback, which is the default for every model.
	 * </p>
	 *
	 * @see #CHAINS
	 */
	@Name(CHAINS)
	@EntryTag("model")
	@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
	Map<String, Chain> getChains();

	/**
	 * Where runs of one model go when it cannot answer, in order.
	 */
	@TagName("model")
	interface Chain extends NamedConfigMandatory, ConfigPart {

		/** Configuration property name for {@link #getFallbacks()}. */
		String FALLBACKS = "fallbacks";

		/**
		 * The model this chain is the way out of.
		 */
		@Override
		@Label("Model")
		@ConfiguredModel
		String getName();

		/**
		 * The models to try instead, in order.
		 *
		 * <p>
		 * Tried from the first onwards, skipping the ones that are themselves marked. A chain
		 * whose entries are all marked fails the run with the error of the last model that was
		 * actually called.
		 * </p>
		 *
		 * @see #FALLBACKS
		 */
		@Name(FALLBACKS)
		@EntryTag("fallback")
		List<Target> getFallbacks();
	}

	/**
	 * One model in a fallback chain.
	 */
	@TagName("fallback")
	interface Target extends ConfigurationItem {

		/** Configuration property name for {@link #getModel()}. */
		String MODEL = "model";

		/**
		 * The model to run on instead, written {@code provider/model} or only {@code model}.
		 *
		 * <p>
		 * Cross-provider is the point: the tool schemas, the response format and the sampling
		 * options are rebuilt for whatever provider serves this model. A model two provider
		 * entries expose has to name the provider it means.
		 * </p>
		 *
		 * @see #MODEL
		 * @see ModelRef
		 */
		@Name(MODEL)
		@Label("Model")
		@com.top_logic.basic.config.annotation.Mandatory
		@Format(ModelRefFormat.class)
		@ConfiguredModel
		ModelRef getModel();
	}
}
