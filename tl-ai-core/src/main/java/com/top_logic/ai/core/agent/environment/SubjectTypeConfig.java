/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.algorithm.ValueConstraint;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.util.model.ModelService;
import com.top_logic.ai.core.agent.AgentFilter;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;

/**
 * What every run about an object of one model type is told about that object.
 *
 * <p>
 * An entry of the subject types of the agent application knowledge. It holds for each run
 * whose subject is an object of the {@link #getType() type} or of one of its subtypes, from every
 * entry point that states a subject, and for every agent the entry names, also for an agent that
 * was created in the running application.
 * </p>
 *
 * @see SubjectTypes
 */
@TagName(SubjectTypeConfig.TAG_NAME)
@DisplayOrder({
	SubjectTypeConfig.TYPE,
	AgentFilter.AGENTS,
	SubjectTypeConfig.FACTS,
	SubjectTypeConfig.INSTRUCTIONS,
})
public interface SubjectTypeConfig extends AgentFilter {

	/** The XML element of an entry. */
	String TAG_NAME = "subject-type";

	/** Configuration property name for {@link #getType()}. */
	String TYPE = "type";

	/** Configuration property name for {@link #getFacts()}. */
	String FACTS = "facts";

	/** Configuration property name for {@link #getInstructions()}. */
	String INSTRUCTIONS = "instructions";

	/**
	 * The model type whose objects this entry is about.
	 *
	 * <p>
	 * The entry holds for an object of this type and of each of its subtypes. When the subject of a
	 * run matches several entries, all of them apply. For one fact name, the entry of the more
	 * specific type wins.
	 * </p>
	 *
	 * @see #TYPE
	 */
	@Name(TYPE)
	@Label("Type")
	@Mandatory
	@Constraint(KnownType.class)
	TLModelPartRef getType();

	/**
	 * What a run about an object of the type is told about the object, one line for each fact.
	 *
	 * <p>
	 * A stable fact stands in the environment block of the system prompt, right after the line
	 * {@code - Subject:}. A fact that is not stable goes with each message, in the per-turn block.
	 * </p>
	 *
	 * @see #FACTS
	 */
	@Name(FACTS)
	@Label("Facts")
	@DefaultContainer
	@EntryTag(Fact.TAG_NAME)
	@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
	List<Fact> getFacts();

	/**
	 * Rule text that each run about an object of the type follows: a function of the subject that
	 * gives the text, see {@link Instructions}.
	 *
	 * <p>
	 * The text stands in the system prompt after the texts of the prompt contributors. It is data:
	 * no placeholder in it is filled, and a tag of a block of the engine in it is made harmless. A
	 * person who may write an attribute that the text reads writes rules for each account that may
	 * read the object.
	 * </p>
	 *
	 * @see #INSTRUCTIONS
	 */
	@Name(INSTRUCTIONS)
	@Label("Instructions")
	@Nullable
	PolymorphicConfiguration<? extends Instructions> getInstructions();

	/**
	 * The rule text of the runs about an object of the {@link SubjectTypeConfig#getType() type}.
	 *
	 * @see SubjectTypeConfig#getInstructions()
	 */
	interface Instructions {

		/**
		 * Computes the rule text that a run about the given subject follows, when the run starts.
		 *
		 * @param subject
		 *        The subject of the run.
		 * @return The rule text. Nothing or an empty text adds no rules.
		 */
		String instructions(TLObject subject);

	}

	/**
	 * One fact about the subject of a run.
	 */
	interface Fact extends TopLogicAgentDefinitions.FactProperties {

		// No @TagName: the tag of the agent's fact would then name two types, and the list of the facts
		// of an agent would offer this one too. The list of the entry names its element.

		/** The XML element of a fact. */
		String TAG_NAME = "fact";

		/**
		 * Function of the subject computing the value, for example
		 * {@code e -> $e.get(`my.module:Event#freeSeats`)}.
		 *
		 * <p>
		 * Evaluated when a run starts, with the rights of the account of the run. A function that
		 * fails or gives an empty value gives no line.
		 * </p>
		 */
		@Name(VALUE)
		@Label("Value")
		@Mandatory
		@NonNullable
		PolymorphicConfiguration<? extends Value> getValue();

		/**
		 * The computation of the value of a {@link Fact} about the subject of a run.
		 *
		 * @see Fact#getValue()
		 */
		interface Value {

			/**
			 * Computes the value of the fact about the given subject when a run starts.
			 *
			 * @param subject
			 *        The subject of the run.
			 * @return The value: a string, or an object whose label is stated. Nothing or an empty
			 *         text gives no line.
			 */
			Object value(TLObject subject);

		}
	}

	/**
	 * Refuses a type that the model does not have.
	 *
	 * <p>
	 * Asked when an administrator saves the service in the service editor. It does not refuse
	 * anything while the application starts: the model is not readable yet when the engine checks
	 * the configuration. A run skips an entry whose type it cannot find, with a log line.
	 * </p>
	 */
	class KnownType extends ValueConstraint<TLModelPartRef> {

		/**
		 * Creates a {@link KnownType} constraint.
		 */
		@CalledByReflection
		public KnownType() {
			super(TLModelPartRef.class);
		}

		@Override
		protected void checkValue(PropertyModel<TLModelPartRef> property) {
			TLModelPartRef type = property.getValue();
			if (type == null || !ModelService.Module.INSTANCE.isActive()) {
				return;
			}
			if (SubjectTypes.resolve(type) == null) {
				property.setProblemDescription(I18NConstants.UNKNOWN_SUBJECT_TYPE__NAME.fill(type.qualifiedName()));
			}
		}
	}
}
