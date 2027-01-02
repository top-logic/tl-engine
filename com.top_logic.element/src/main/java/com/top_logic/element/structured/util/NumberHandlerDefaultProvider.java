/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.structured.util;

import java.text.DecimalFormat;
import java.text.SimpleDateFormat;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.algorithm.ValueConstraint;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.func.Function1;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.values.edit.annotation.DynamicMandatory;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;
import com.top_logic.model.provider.DefaultProvider;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link DefaultProvider} that creates unique identifiers with some built-in formatting.
 * 
 * <p>
 * The created sequence number within the identifier is guaranteed to be continuous. Therefore, the
 * identifier is only created in the transaction that creates the object. In a create form, the
 * attribute is still empty and should be hidden.
 * </p>
 * 
 * @see NumberHandler The source of identifiers.
 * @see SequenceDefaultProvider Corresponding {@link DefaultProvider} for integer attributes.
 */
@Label("Generated ID")
@TargetType(TLTypeKind.STRING)
public class NumberHandlerDefaultProvider extends AbstractConfiguredInstance<NumberHandlerDefaultProvider.Config>
		implements DefaultProvider {

	/**
	 * Configuration of a {@link NumberHandlerDefaultProvider}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	@DisplayOrder({
		Config.SEQUENCE_NAME,
		Config.PATTERN,
		Config.NUMBER_PATTERN,
		Config.DATE_PATTERN,
		Config.DYNAMIC_SEQUENCE_NAME,
	})
	public static interface Config
			extends PolymorphicConfiguration<NumberHandlerDefaultProvider> {

		/** Name of the configuration option configure {@link #getSequenceName()}. */
		String SEQUENCE_NAME = "sequence-name";

		/** @see #getPattern() */
		String PATTERN = "pattern";

		/** @see #getNumberPattern() */
		String NUMBER_PATTERN = "number-pattern";

		/** @see #getDatePattern() */
		String DATE_PATTERN = "date-pattern";

		/** @see #getDynamicSequenceName() */
		String DYNAMIC_SEQUENCE_NAME = "dynamic-sequence-name";

		/**
		 * Identifier for the sequence of numbers.
		 * 
		 * <p>
		 * The same value in {@link #getSequenceName()} in the default specification of multiple
		 * attributes guarantee that the generated numbers for all those attributes are unique.
		 * Using different {@link #getSequenceName()}s result in the same number to be assigned to
		 * different attributes with such a default specification.
		 * </p>
		 */
		@Name(SEQUENCE_NAME)
		@Mandatory
		String getSequenceName();

		/**
		 * @see #getSequenceName()
		 */
		void setSequenceName(String value);

		/**
		 * Template for the generated ID.
		 * 
		 * <p>
		 * The template must contain the placeholder {@value SequenceIdGenerator#NUMBER_PLACEHOLDER}
		 * that is replaced with a consecutive number. The format of this number is given in
		 * {@link #getNumberPattern()}. If {@link #getDynamicSequenceName()} is given, the pattern
		 * may also contain the placeholder {@value SequenceIdGenerator#OBJECT_PLACEHOLDER} to add
		 * an indication of the number range to the ID. If {@link #getDatePattern()} is given, the
		 * pattern may contain the placeholder {@value SequenceIdGenerator#DATE_PLACEHOLDER} to add
		 * an indication of the time slot the number range belongs to.
		 * </p>
		 */
		@Name(PATTERN)
		@Constraint(ContainsNumberPattern.class)
		@StringDefault(SequenceIdGenerator.NUMBER_PLACEHOLDER)
		@Label("ID pattern")
		String getPattern();

		/**
		 * @see #getPattern()
		 */
		void setPattern(String pattern);

		/**
		 * Format of the consecutive number added to the generated ID.
		 * 
		 * <p>
		 * The formatted value replaces the {@value SequenceIdGenerator#NUMBER_PLACEHOLDER}
		 * placeholder in {@link #getPattern()}.
		 * </p>
		 * 
		 * <p>
		 * The value must be a valid {@link DecimalFormat} format pattern.
		 * </p>
		 * 
		 * <p>
		 * The value <code>000</code> formats the number with three digits including leading zeros,
		 * while <code>#</code> formats the number with as much digits as required without leading
		 * zeros.
		 * </p>
		 * 
		 * @see DecimalFormat
		 */
		@Name(NUMBER_PATTERN)
		@Constraint(IsNumberFormatPattern.class)
		@StringDefault("#")
		@Label("Number format")
		String getNumberPattern();

		/**
		 * @see #getNumberPattern()
		 */
		void setNumberPattern(String pattern);

		/**
		 * Format of the current date to use as part of the ID.
		 * 
		 * <p>
		 * For example, the following pattern letters can be used:
		 * </p>
		 * 
		 * <blockquote>
		 * <table>
		 * <tr>
		 * <th>Pattern</th>
		 * <th>Description</th>
		 * <th>Example</th>
		 * </tr>
		 * <tr>
		 * <td><code>yyyy</code></td>
		 * <td>Year</td>
		 * <td><code>1996</code></td>
		 * </tr>
		 * <tr>
		 * <td><code>MM</code></td>
		 * <td>Month in year</td>
		 * <td><code>07</code></td>
		 * </tr>
		 * <tr>
		 * <td><code>ww</code></td>
		 * <td>Week in year</td>
		 * <td><code>27</code></td>
		 * </tr>
		 * <tr>
		 * <td><code>dd</code></td>
		 * <td>Day in month</td>
		 * <td><code>10</code></td>
		 * </tr>
		 * <tr>
		 * <td><code>HH</code></td>
		 * <td>Hour in day (0-23)</td>
		 * <td><code>0</code></td>
		 * </tr>
		 * <tr>
		 * <td><code>mm</code></td>
		 * <td>Minute in hour</td>
		 * <td><code>30</code></td>
		 * </tr>
		 * <tr>
		 * <td><code>ss</code></td>
		 * <td>Second in minute</td>
		 * <td><code>55</code></td>
		 * </tr>
		 * <tr>
		 * <td><code>SSS</code></td>
		 * <td>Millisecond</td>
		 * <td><code>978</code></td>
		 * </tr>
		 * </table>
		 * </blockquote>
		 * 
		 * <p>
		 * If a value is given, the generated numbers start a new sequence for each unique value
		 * produced by this format. E.g. when using the value <code>yyyy</code> a new sequence of
		 * numbers is started for each year.
		 * </p>
		 * 
		 * <p>
		 * The formatted value replaces the {@value SequenceIdGenerator#DATE_PLACEHOLDER}
		 * placeholder in {@link #getPattern()}.
		 * </p>
		 * 
		 * @implNote A complete documentation of the possible format symbols can be found in
		 *           {@link SimpleDateFormat}.
		 */
		@Nullable
		@Name(DATE_PATTERN)
		@Constraint(IsDateFormatPattern.class)
		@DynamicMandatory(fun = IfHasDatePlaceholder.class, args = @Ref(PATTERN))
		@Label("Date format")
		String getDatePattern();
		
		/**
		 * @see #getDatePattern()
		 */
		void setDatePattern(String pattern);

		/**
		 * {@link LabelProvider Function} computing a dynamic sequence name based on the context, in
		 * which a new object is created.
		 * 
		 * <p>
		 * If given, a new sequence of numbers is started for each unique value computed from the
		 * creation context of the object.
		 * </p>
		 * 
		 * <p>
		 * The computed value replaces the {@value SequenceIdGenerator#OBJECT_PLACEHOLDER}
		 * placeholder in {@link #getPattern()}.
		 * </p>
		 */
		@Name(DYNAMIC_SEQUENCE_NAME)
		@DynamicMandatory(fun = IfHasObjectPlaceholder.class, args = @Ref(PATTERN))
		PolymorphicConfiguration<? extends DynamicSequenceName> getDynamicSequenceName();

		/**
		 * @see #getDynamicSequenceName()
		 */
		void setDynamicSequenceName(PolymorphicConfiguration<? extends DynamicSequenceName> value);

		/**
		 * {@link ValueConstraint} checking that the value contains the number pattern.
		 */
		class ContainsNumberPattern extends ValueConstraint<String> {

			/**
			 * Creates a {@link ContainsNumberPattern}.
			 */
			public ContainsNumberPattern() {
				super(String.class);
			}

			@Override
			protected void checkValue(PropertyModel<String> propertyModel) {
				String value = propertyModel.getValue();

				if (value.indexOf(SequenceIdGenerator.NUMBER_PLACEHOLDER) < 0) {
					propertyModel.setProblemDescription(
						I18NConstants.ERROR_NUMBER_HANDLER_NO_NUMBER_PATTERN
							.fill(SequenceIdGenerator.NUMBER_PLACEHOLDER));
				}
			}

		}

		/**
		 * Decides whether the given value contains the
		 * {@value SequenceIdGenerator#DATE_PLACEHOLDER}.
		 */
		class IfHasDatePlaceholder extends Function1<Boolean, String> {
			@Override
			public Boolean apply(String value) {
				return Boolean.valueOf(value.indexOf(SequenceIdGenerator.DATE_PLACEHOLDER) >= 0);
			}
		}

		/**
		 * Decides whether the given value contains the
		 * {@value SequenceIdGenerator#OBJECT_PLACEHOLDER}.
		 */
		class IfHasObjectPlaceholder extends Function1<Boolean, String> {
			@Override
			public Boolean apply(String value) {
				return Boolean.valueOf(value.indexOf(SequenceIdGenerator.OBJECT_PLACEHOLDER) >= 0);
			}
		}

		/**
		 * {@link ValueConstraint} checking that the value is a valid number format pattern.
		 */
		class IsNumberFormatPattern extends ValueConstraint<String> {

			/**
			 * Creates a {@link IsNumberFormatPattern}.
			 */
			public IsNumberFormatPattern() {
				super(String.class);
			}

			@Override
			protected void checkValue(PropertyModel<String> propertyModel) {
				String value = propertyModel.getValue();
				if (StringServices.isEmpty(value)) {
					return;
				}
				try {
					createDecimalFormat(value);
				} catch (IllegalArgumentException ex) {
					propertyModel.setProblemDescription(
						I18NConstants.ERROR_NUMBER_HANDLER_INVALID_NUMBER_PATTERN);
				}
			}

			private DecimalFormat createDecimalFormat(String value) throws IllegalArgumentException {
				return new DecimalFormat(value);
			}
		}

		/**
		 * {@link ValueConstraint} checking that the value is a valid number format pattern.
		 */
		class IsDateFormatPattern extends ValueConstraint<String> {

			/**
			 * Creates a {@link IsNumberFormatPattern}.
			 */
			public IsDateFormatPattern() {
				super(String.class);
			}

			@Override
			protected void checkValue(PropertyModel<String> propertyModel) {
				String value = propertyModel.getValue();
				if (StringServices.isEmpty(value)) {
					return;
				}
				try {
					CalendarUtil.newSimpleDateFormat(value);
				} catch (IllegalArgumentException ex) {
					propertyModel.setProblemDescription(
						I18NConstants.ERROR_NUMBER_HANDLER_INVALID_DATE_PATTERN);
				}
			}
		}

	}

	/** How often allocating a number is tried, before the creation of the object fails. */
	private static final int RETRY_COUNT = 3;

	private final NumberHandler _generator;

	/**
	 * Creates a new {@link NumberHandlerDefaultProvider} from the given configuration.
	 * 
	 * @param context
	 *        {@link InstantiationContext} to instantiate sub configurations.
	 * @param config
	 *        Configuration for this {@link NumberHandlerDefaultProvider}.
	 * 
	 * @throws ConfigurationException
	 *         iff configuration is invalid.
	 */
	public NumberHandlerDefaultProvider(InstantiationContext context, Config config) throws ConfigurationException {
		super(context, config);
		String sequenceName = config.getSequenceName();
		String idPattern = config.getPattern();
		String numberPattern = config.getNumberPattern();
		String datePattern = config.getDatePattern();
		DynamicSequenceName dynamicSequence = context.getInstance(config.getDynamicSequenceName());
		_generator =
			new SequenceIdGenerator(sequenceName, idPattern, numberPattern, datePattern, dynamicSequence, RETRY_COUNT);
	}

	/**
	 * The number is allocated from a continuous sequence and can therefore only be generated in
	 * the transaction that creates the object.
	 */
	@Override
	public boolean isComputedInTransaction() {
		return true;
	}

	@Override
	public Object createDefault(Object context, TLStructuredTypePart attribute) {
		try {
			return _generator.generateId(context);
		} catch (GenerateNumberException ex) {
			ResKey reason = I18NConstants.ERROR_CREATE_NUMBER_HANDLER_DEFAULT__NUMBER_HANDLER__ATTRIBUTE
				.fill(getConfig().getSequenceName(), attribute.getName());
			throw new TopLogicException(reason, ex);
		}
	}

}

