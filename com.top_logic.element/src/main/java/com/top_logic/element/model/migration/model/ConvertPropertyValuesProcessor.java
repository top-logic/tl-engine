/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.model.TLProperty;
import com.top_logic.model.migration.data.QualifiedPartName;

/**
 * {@link MigrationProcessor} converting the values of a {@link TLProperty} to the data type of
 * another one.
 *
 * <p>
 * The values of all objects are converted in all revisions. The values of the converted property are
 * kept, they are deleted with the property by a {@link DeleteTLPropertyProcessor}.
 * </p>
 *
 * <p>
 * The migration fails, if a value cannot be converted. The error message contains the number of these
 * values and some examples.
 * </p>
 */
public class ConvertPropertyValuesProcessor extends AbstractConfiguredInstance<ConvertPropertyValuesProcessor.Config<?>>
		implements MigrationProcessor {

	/**
	 * Configuration options for {@link ConvertPropertyValuesProcessor}.
	 */
	@TagName("convert-property-values")
	public interface Config<I extends ConvertPropertyValuesProcessor> extends PolymorphicConfiguration<I> {

		/** Configuration name of {@link #getSource()}. */
		String SOURCE = "source";

		/** Configuration name of {@link #getTarget()}. */
		String TARGET = "target";

		/** Configuration name of {@link #getConversion()}. */
		String CONVERSION = "conversion";

		/**
		 * Qualified name of the {@link TLProperty} with the values to convert.
		 */
		@Name(SOURCE)
		@Mandatory
		QualifiedPartName getSource();

		/** @see #getSource() */
		void setSource(QualifiedPartName value);

		/**
		 * Qualified name of the {@link TLProperty} that gets the converted values.
		 */
		@Name(TARGET)
		@Mandatory
		QualifiedPartName getTarget();

		/** @see #getTarget() */
		void setTarget(QualifiedPartName value);

		/**
		 * The rule that maps a value to the new value.
		 *
		 * <p>
		 * By default, a value is converted between text, number, date, and boolean, if the result
		 * represents the same value.
		 * </p>
		 */
		@Name(CONVERSION)
		@ItemDefault(DefaultPropertyValueConversion.class)
		PolymorphicConfiguration<? extends PropertyValueConversion> getConversion();

	}

	private final PropertyValueConversion _conversion;

	/**
	 * Creates a {@link ConvertPropertyValuesProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ConvertPropertyValuesProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
		_conversion = context.getInstance(config.getConversion());
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		try {
			new PropertyConversion(context, log, connection, getConfig().getSource(), getConfig().getTarget(),
				_conversion).perform();
		} catch (Exception ex) {
			log.error("Converting the values of the property '"
				+ PropertyStorageMigration.qualifiedName(getConfig().getSource()) + "' failed at "
				+ getConfig().location() + ": " + ex.getMessage(), ex);
		}
	}

}
