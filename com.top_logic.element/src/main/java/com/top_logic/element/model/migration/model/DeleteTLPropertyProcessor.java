/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import org.w3c.dom.Document;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.migration.DropColumnProcessor;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.model.TLProperty;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.QualifiedPartName;
import com.top_logic.model.migration.data.TypePart;

/**
 * {@link MigrationProcessor} deleting no longer used {@link TLProperty}.
 * 
 * <p>
 * The values of all instances of the owner and its specializations are deleted in all revisions. A
 * database column derived from the model is dropped, if no other property uses it. A declared column
 * is not changed, it is removed with a {@link DropColumnProcessor}. Deleting an override keeps the
 * values.
 * </p>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class DeleteTLPropertyProcessor extends TLModelBaseLineMigrationProcessor<DeleteTLPropertyProcessor.Config> {

	/**
	 * Configuration options of {@link DeleteTLPropertyProcessor}.
	 */
	@TagName("delete-property")
	public interface Config extends TLModelBaseLineMigrationProcessor.Config<DeleteTLPropertyProcessor> {

		/**
		 * Qualified name of the {@link TLProperty} to delete.
		 */
		@Mandatory
		QualifiedPartName getName();

		/**
		 * Setter for {@link #getName()}.
		 */
		void setName(QualifiedPartName value);

	}

	private Util _util;

	/**
	 * Creates a {@link DeleteTLPropertyProcessor} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DeleteTLPropertyProcessor(InstantiationContext context, Config config) {
		super(context, config);
	}

	private boolean internalDoMigration(MigrationContext context, Log log, PooledConnection connection,
			Document tlModel) throws Exception {
		QualifiedPartName partToDelete = getConfig().getName();

		TypePart typePart;
		try {
			typePart = _util.getTLTypePartOrFail(connection, partToDelete);
		} catch (MigrationException ex) {
			log.info(
				"No part with name '" + _util.qualifiedName(partToDelete) + "' to delete available at "
					+ getConfig().location(),
				Log.WARN);
			return false;
		}

		return PropertyStorageMigration.delete(context, log, connection, typePart, partToDelete, () -> {
			_util.deleteModelPart(connection, typePart);
			boolean updateModelBaseline =
				tlModel == null ? false : deleteTypePartFromModelBaseline(log, tlModel, partToDelete, typePart);
			log.info("Deleted model part " + _util.toString(typePart));
			return updateModelBaseline;
		});
	}

	private boolean deleteTypePartFromModelBaseline(Log log, Document tlModel, QualifiedPartName partName,
			TypePart part) {
		switch (part.getKind()) {
			case ASSOCIATION_END:
			case ASSOCIATION_PROPERTY:
				return false;
			case CLASSIFIER:
			case CLASS_PROPERTY:
			case REFERENCE:
				return MigrationUtils.deleteTypePart(log, tlModel, partName);
		}
		throw new UnreachableAssertion("Uncovered kind: " + part.getKind());
	}

	@Override
	public boolean migrateTLModel(MigrationContext context, Log log, PooledConnection connection, Document tlModel) {
		try {
			_util = context.getSQLUtils();
			return internalDoMigration(context, log, connection, tlModel);
		} catch (Exception ex) {
			log.error("Delete tl property migration failed at " + getConfig().location(), ex);
			return false;
		}
	}

}
