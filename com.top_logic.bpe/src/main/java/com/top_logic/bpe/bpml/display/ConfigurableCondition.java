/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.bpml.display;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.func.Function1;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.bpml.model.SequenceFlow;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * {@link RuleCondition} that determines either a {@link SequenceFlow} can be accessed or not and
 * under which circumstances.
 *
 * @author <a href="mailto:Jonathan.Hüsing@top-logic.com">Jonathan Hüsing</a>
 */
public class ConfigurableCondition extends AbstractConfiguredInstance<ConfigurableCondition.Config<?>> implements RuleCondition {

	private final Config.AccessCondition _condition;

	private final RuleType _ruleType;

	private final ResKey _message;

	/**
	 * Creates a {@link ConfigurableCondition}.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public ConfigurableCondition(InstantiationContext context, Config<?> config) {
		super(context, config);

		_ruleType = config.getRuleType();
		_condition = context.getInstance(config.getCondition());
		_message = config.getMessage();
	}

	/**
	 * Configuration options for {@link RuleCondition}.
	 */
	@DisplayOrder({
		Config.RULETYPE,
		Config.CONDITION,
		Config.MESSAGE,
	})
	public interface Config<I extends RuleCondition> extends PolymorphicConfiguration<I> {

		/**
		 * @see #getCondition()
		 */
		String CONDITION = "condition";

		/**
		 * @see #getRuleType()
		 */
		String RULETYPE = "rule-type";

		/**
		 * @see #getMessage()
		 */
		String MESSAGE = "message";

		@Override
		@ClassDefault(ConfigurableCondition.class)
		Class<? extends I> getImplementationClass();

		/**
		 * The decision whether the {@link SequenceFlow} is accessible.
		 */
		@Name(CONDITION)
		@Mandatory
		PolymorphicConfiguration<? extends AccessCondition> getCondition();

		/**
		 * Defines rule enforcement for {@link SequenceFlow} transitions when a
		 * {@link ConfigurableCondition} evaluates to false.
		 *
		 * <p>
		 * Default - Block {@link SequenceFlow} and show error message.
		 * </p>
		 * 
		 * <p>
		 * Hidden - Hide {@link SequenceFlow} from the transitions offered to the user
		 * </p>
		 * 
		 * <p>
		 * Warning - Allow {@link SequenceFlow} but let the user confirm a warning
		 * </p>
		 */
		@Name(RULETYPE)
		RuleType getRuleType();

		/**
		 * The {@link ResKey} to be shown, when the condition is not met.
		 */
		@Name(MESSAGE)
		@DynamicMode(fun = IsHidden.class, args = @Ref(RULETYPE))
		ResKey getMessage();

		/**
		 * Decision whether a {@link SequenceFlow} with a {@link ConfigurableCondition} is
		 * accessible.
		 */
		interface AccessCondition {

			/**
			 * Checks whether the {@link SequenceFlow} is accessible for the given process.
			 *
			 * @param process
			 *        The process whose token is about to pass the {@link SequenceFlow}.
			 * @param message
			 *        The configured {@link Config#getMessage() message}, <code>null</code> if
			 *        none is configured.
			 * @return <code>true</code>, if the {@link SequenceFlow} is accessible. A
			 *         {@link ResKey} or a text to deny access with this message.
			 *         <code>false</code> or <code>null</code> to deny access with the configured
			 *         {@link Config#getMessage() message}, or with a default message for the
			 *         {@link Config#getRuleType() rule type}, if no message is configured.
			 */
			Object check(ProcessExecution process, ResKey message);

		}

		/**
		 * Function determining the visibility of {@link Config#getMessage()}.
		 */
		class IsHidden extends Function1<FieldMode, RuleType> {
			@Override
			public FieldMode apply(RuleType type) {
				return type == RuleType.HIDDEN ? FieldMode.INVISIBLE : FieldMode.ACTIVE;
			}
		}
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * If the condition reads a value the user must not read ({@link ReadDenied}), the condition is
	 * not satisfied and the message is {@link ReadDenied#getErrorKey()}.
	 * </p>
	 */
	@Override
	public ResKey getMessage(ProcessExecution process) {
		Object resultMessage =
			ReadDenied.orElse(() -> _condition.check(process, _message), ReadDenied.INSTANCE.getErrorKey());
		if (resultMessage instanceof ResKey key) {
			return key;
		}
		if (resultMessage instanceof String keyString) {
			return ResKey.text(keyString);
		}
		if (resultMessage instanceof Boolean booleanResult) {
			if (booleanResult.booleanValue()) {
				return null;
			}
		}
		if (_message != null) {
			return _message;
		}
		if (_ruleType == RuleType.WARNING) {
			return I18NConstants.DEFAULT_MESSAGE_WARNING;
		}
		return I18NConstants.DEFAULT_MESSAGE_ERROR;
	}

	/**
	 * Returns the chosen {@link RuleType}
	 */
	@Override
	public RuleType getRuleType() {
		return _ruleType;
	}

}
