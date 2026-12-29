/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.dob.DataObjectException;
import com.top_logic.element.meta.kbbased.storage.ForeignKeyStorage;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.migration.MigrationPostProcessor;

/**
 * {@link MigrationPostProcessor} that moves the values of a single-valued reference from the
 * generic association storage to the column a {@link ForeignKeyStorage} reads them from.
 *
 * <p>
 * The column has the name of the reference. It must exist, e.g. because a processor of the same
 * migration added it. An object that already has a value in the column keeps it. Without a stored
 * link, nothing is changed.
 * </p>
 */
public class MoveLinksToColumnProcessor extends AbstractConfiguredInstance<MoveLinksToColumnProcessor.Config>
		implements MigrationPostProcessor {

	/**
	 * Configuration options of {@link MoveLinksToColumnProcessor}.
	 */
	public interface Config extends PolymorphicConfiguration<MoveLinksToColumnProcessor> {

		/** @see #getModule() */
		String MODULE = "module";

		/** @see #getType() */
		String TYPE = "type";

		/** @see #getReference() */
		String REFERENCE = "reference";

		/**
		 * Name of the model module defining the {@link #getType() type}.
		 */
		@Mandatory
		@Name(MODULE)
		String getModule();

		/**
		 * Local name of the class defining the {@link #getReference() reference}.
		 */
		@Mandatory
		@Name(TYPE)
		String getType();

		/**
		 * Name of the reference whose values are moved.
		 */
		@Mandatory
		@Name(REFERENCE)
		String getReference();
	}

	/**
	 * Creates a {@link MoveLinksToColumnProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public MoveLinksToColumnProcessor(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public void afterMigration(Log log, KnowledgeBase kb) {
		String reference = getConfig().getReference();
		try {
			StoredModel model = new StoredModel(kb, getConfig().getModule());
			List<KnowledgeAssociation> links = model.links(model.type(getConfig().getType()), reference);
			for (KnowledgeAssociation link : links) {
				KnowledgeItem object = link.getSourceObject();
				if (object.getAttributeValue(reference) == null) {
					object.setAttributeValue(reference, link.getDestinationObject());
				}
				kb.delete(link);
			}
			log.info("Moved " + links.size() + " value(s) of the reference '" + reference + "' of '"
				+ getConfig().getType() + "' to its column.");
		} catch (DataObjectException ex) {
			throw new KnowledgeBaseRuntimeException(
				"The values of the reference '" + reference + "' cannot be moved to its column.", ex);
		}
	}

}
