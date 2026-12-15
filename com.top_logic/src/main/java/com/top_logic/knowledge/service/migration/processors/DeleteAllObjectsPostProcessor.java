/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.format.RegExpValueProvider;
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.migration.MigrationPostProcessor;

/**
 * {@link MigrationPostProcessor} deleting every object stored in a table, or those of them whose value
 * of an attribute matches a pattern.
 *
 * <p>
 * The objects are deleted through the {@link KnowledgeBase}, not by SQL: their generic (flex)
 * attribute values and the links they are an end of go with them, as they do with every other
 * deletion. Use it for objects that are to be dropped as a whole, whose attributes do not all live
 * in their own table.
 * </p>
 */
public class DeleteAllObjectsPostProcessor extends AbstractConfiguredInstance<DeleteAllObjectsPostProcessor.Config<?>>
		implements MigrationPostProcessor {

	/**
	 * Configuration options for {@link DeleteAllObjectsPostProcessor}.
	 */
	public interface Config<I extends DeleteAllObjectsPostProcessor> extends PolymorphicConfiguration<I> {

		/** Configuration name of {@link #getTable()}. */
		String TABLE = "table";

		/**
		 * Name of the table whose objects are deleted.
		 */
		@Name(TABLE)
		@Mandatory
		String getTable();

		/** Configuration name of {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		/** Configuration name of {@link #getPattern()}. */
		String PATTERN = "pattern";

		/**
		 * Name of the attribute whose value decides which objects are deleted.
		 *
		 * <p>
		 * Empty to delete every object of the table. When given, {@link #getPattern()} must be given
		 * too.
		 * </p>
		 */
		@Name(ATTRIBUTE)
		@Nullable
		String getAttribute();

		/**
		 * Regular expression an object's value of {@link #getAttribute()} must contain a match of,
		 * for the object to be deleted.
		 *
		 * <p>
		 * The value is compared as text; an object without a value is kept.
		 * </p>
		 */
		@Name(PATTERN)
		@Nullable
		@Format(RegExpValueProvider.class)
		Pattern getPattern();
	}

	/**
	 * Creates a {@link DeleteAllObjectsPostProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public DeleteAllObjectsPostProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
		if ((config.getAttribute() == null) != (config.getPattern() == null)) {
			context.error("Either both or none of '" + Config.ATTRIBUTE + "' and '" + Config.PATTERN
				+ "' must be given at " + config.location());
		}
	}

	@Override
	public void afterMigration(Log log, KnowledgeBase kb) {
		String table = getConfig().getTable();
		List<KnowledgeObject> objects = new ArrayList<>();
		for (KnowledgeObject object : kb.getAllKnowledgeObjects(table)) {
			if (matches(log, object)) {
				objects.add(object);
			}
		}
		KBUtils.deleteAllKI(objects.iterator());
		log.info("Deleted " + objects.size() + " object(s) from table '" + table + "'.");
	}

	private boolean matches(Log log, KnowledgeObject object) {
		String attribute = getConfig().getAttribute();
		if (attribute == null) {
			return true;
		}
		Object value;
		try {
			value = object.getAttributeValue(attribute);
		} catch (NoSuchAttributeException ex) {
			log.error("The objects of table '" + getConfig().getTable() + "' have no attribute '" + attribute
				+ "'; nothing is deleted.", ex);
			return false;
		}
		return value != null && getConfig().getPattern().matcher(value.toString()).find();
	}

}
