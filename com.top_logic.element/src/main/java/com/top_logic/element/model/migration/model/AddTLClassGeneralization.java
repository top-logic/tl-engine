/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import java.sql.SQLException;
import java.util.List;

import org.w3c.dom.Document;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.config.ExtendsConfig;
import com.top_logic.element.config.ObjectTypeConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.model.TLClass;
import com.top_logic.model.impl.generated.TLObjectBase;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.QualifiedTypeName;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypeGeneralization;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;

/**
 * {@link MigrationProcessor} creating generalizations from a {@link TLClass} to a list of other
 * {@link TLClass}es.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class AddTLClassGeneralization extends TLModelBaseLineMigrationProcessor<AddTLClassGeneralization.Config> {

	private static final String QUALIFIED_TL_OBJECT_NAME =
		TLModelUtil.qualifiedName(TlModelFactory.TL_MODEL_STRUCTURE, TLObjectBase.TL_OBJECT_TYPE);

	/**
	 * Configuration options of {@link AddTLClassGeneralization}.
	 */
	@TagName("add-class-generalizations")
	public interface Config extends TLModelBaseLineMigrationProcessor.Config<AddTLClassGeneralization> {

		/**
		 * Qualified name of the {@link TLClass} to add generalizations for.
		 */
		@Mandatory
		QualifiedTypeName getName();

		/**
		 * Setter for {@link #getName()}.
		 */
		void setName(QualifiedTypeName name);

		/**
		 * The extended types.
		 */
		@Name(ObjectTypeConfig.GENERALIZATIONS)
		@EntryTag(ExtendsConfig.TAG_NAME)
		List<Generalization> getGeneralizations();
	}

	/**
	 * Configuration of a generalization.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface Generalization extends ConfigurationItem {

		/**
		 * The extended type.
		 */
		@Mandatory
		@Name(ExtendsConfig.TYPE)
		QualifiedTypeName getType();

		/**
		 * Setter for {@link #getType()}.
		 */
		void setType(QualifiedTypeName type);

	}

	private Util _util;

	/**
	 * Creates a {@link AddTLClassGeneralization} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AddTLClassGeneralization(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public boolean migrateTLModel(MigrationContext context, Log log, PooledConnection connection, Document tlModel) {
		try {
			_util = context.getSQLUtils();
			return internalDoMigration(log, connection, tlModel);
		} catch (Exception ex) {
			log.error("Adding generalization extension migration failed at " + getConfig().location(), ex);
			return false;
		}
	}

	private boolean internalDoMigration(Log log, PooledConnection connection, Document tlModel) throws Exception {
		QualifiedTypeName specialisation = getConfig().getName();
		if (_util.getTLTypeOrWarn(log, connection, specialisation,
			"Adding generalizations to '" + _util.qualifiedName(specialisation) + "'") == null) {
			return false;
		}
		boolean updateModelBaseline = false;
		for (Generalization generalization : getConfig().getGeneralizations()) {
			QualifiedTypeName typeName = generalization.getType();
			boolean added = _util.addGeneralisation(connection, specialisation, typeName);
			if (tlModel == null) {
				// skip model baseline change
			} else if (TlModelFactory.TL_MODEL_STRUCTURE.equals(specialisation.getModuleName())) {
				updateModelBaseline |= MigrationUtils.addGeneralisation(log, tlModel, specialisation, typeName);
			} else if (QUALIFIED_TL_OBJECT_NAME.equals(typeName.getName())) {
				/* A type without generalizations in the model baseline extends TLObject implicitly.
				 * Only a type with other generalizations needs it written. */
				if (MigrationUtils.hasGeneralisations(log, tlModel, specialisation)) {
					updateModelBaseline |= MigrationUtils.addGeneralisation(log, tlModel, specialisation, typeName);
				}
			} else {
				if (!MigrationUtils.hasGeneralisations(log, tlModel, specialisation)
					&& extendsTLObject(connection, specialisation)) {
					/* The implicit TLObject generalization of the model baseline must be written
					 * before the first other generalization, otherwise the baseline loses it. */
					updateModelBaseline |= MigrationUtils.addGeneralisation(log, tlModel,
						specialisation.getModuleName(), specialisation.getTypeName(),
						TlModelFactory.TL_MODEL_STRUCTURE, TLObjectBase.TL_OBJECT_TYPE);
				}
				updateModelBaseline |= MigrationUtils.addGeneralisation(log, tlModel, specialisation, typeName);
			}
			if (added) {
				log.info(
					"Added generalisation "
						+ _util.qualifiedName(typeName) + " to "
						+ _util.qualifiedName(specialisation));
			} else {
				log.info("Generalisation " + _util.qualifiedName(typeName) + " of "
					+ _util.qualifiedName(specialisation) + " already exists.", Log.WARN);
			}
		}
		return updateModelBaseline;
	}

	private boolean extendsTLObject(PooledConnection connection, QualifiedTypeName specialisation)
			throws SQLException, MigrationException {
		Type type = _util.getTLTypeOrFail(connection, specialisation);
		Type tlObject = _util.getTLTypeOrFail(connection, TLContext.TRUNK_ID, TlModelFactory.TL_MODEL_STRUCTURE,
			TLObjectBase.TL_OBJECT_TYPE);
		for (TypeGeneralization link : _util.getGeneralizations(connection, type)) {
			if (link.getDestination().equals(tlObject.getID())) {
				return true;
			}
		}
		return false;
	}

}
